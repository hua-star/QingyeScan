package io.qingye.scan;

import static java.nio.charset.StandardCharsets.*;

import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Exports {
  static class Page {
    File jpeg;
    int w, h;
    String text;
    List<Reader.Line> lines;

    Page(File file, int w, int h, String text, List<Reader.Line> lines) {
      jpeg = file;
      this.w = w;
      this.h = h;
      this.text = text;
      this.lines = lines;
    }
  }

  static void transfer(InputStream in, OutputStream out) throws IOException {
    byte[] buf = new byte[65536];
    int n;
    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
  }

  static void copy(File f, OutputStream out) throws IOException {
    try (InputStream in = new FileInputStream(f)) {
      transfer(in, out);
    }
  }

  static String num(double x) {
    return String.format(Locale.US, "%.3f", x);
  }

  static String hex(String s) {
    StringBuilder out = new StringBuilder();
    for (byte b : s.getBytes(UTF_16BE)) {
      out.append("0123456789ABCDEF".charAt((b & 255) >> 4));
      out.append("0123456789ABCDEF".charAt(b & 15));
    }
    return out.toString();
  }

  static class Pdf extends FilterOutputStream {
    long pos;
    long[] ref;

    Pdf(OutputStream out, int n) {
      super(out);
      ref = new long[n * 3 + 6];
    }

    public void write(int b) throws IOException {
      out.write(b);
      pos++;
    }

    public void write(byte[] b, int off, int len) throws IOException {
      out.write(b, off, len);
      pos += len;
    }

    void put(String s) throws IOException {
      write(s.getBytes(ISO_8859_1));
    }

    void obj(int i, String content) throws IOException {
      ref[i] = pos;
      put(i + " 0 obj\n" + content);
    }

    void stream(int id, String content) throws IOException {
      obj(
          id,
          "<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream\nendobj\n");
    }

    void make(List<Page> pages, boolean a4) throws IOException {
      put("%PDF-1.7\n%âãÏÓ\n");
      obj(1, "<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
      StringBuilder kids = new StringBuilder();
      for (int i = 0; i < pages.size(); i++) kids.append(6 + i * 3).append(" 0 R ");
      obj(2, "<< /Type /Pages /Count " + pages.size() + " /Kids [ " + kids + " ] >>\nendobj\n");
      obj(
          3,
          "<< /Type /Font /Subtype /Type0 /BaseFont /STSong-Light /Encoding /UniGB-UCS2-H"
              + " /DescendantFonts [4 0 R] /ToUnicode 5 0 R >>\n"
              + "endobj\n");
      obj(
          4,
          "<< /Type /Font /Subtype /CIDFontType0 /BaseFont /STSong-Light /CIDSystemInfo <<"
              + " /Registry (Adobe) /Ordering (GB1) /Supplement 4 >> /DW 1000 >>\n"
              + "endobj\n");
      stream(
          5,
          "/CIDInit /ProcSet findresource begin\n"
              + "12 dict begin\n"
              + "begincmap\n"
              + "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n"
              + "/CMapName /QY-UCS def\n"
              + "/CMapType 2 def\n"
              + "1 begincodespacerange\n"
              + "<0000> <FFFF>\n"
              + "endcodespacerange\n"
              + "1 beginbfrange\n"
              + "<0000> <FFFF> <0000>\n"
              + "endbfrange\n"
              + "endcmap\n"
              + "CMapName currentdict /CMap defineresource pop\n"
              + "end\n"
              + "end");
      int id = 6;
      for (Page p : pages) {
        double pw = p.w > p.h ? 841.89 : 595.28, ph = p.w > p.h ? 595.28 : 841.89;
        double scale = Math.min(pw / p.w, ph / p.h), w = p.w * scale, h = p.h * scale;
        if (!a4) {
          pw = w;
          ph = h;
        }
        double x = (pw - w) / 2, y = (ph - h) / 2;
        obj(
            id,
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 "
                + num(pw)
                + " "
                + num(ph)
                + "] /Resources << /XObject << /I "
                + (id + 1)
                + " 0 R >> /Font << /F 3 0 R >> >> /Contents "
                + (id + 2)
                + " 0 R >>\nendobj\n");
        obj(
            id + 1,
            "<< /Type /XObject /Subtype /Image /Width "
                + p.w
                + " /Height "
                + p.h
                + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "
                + p.jpeg.length()
                + " >>\nstream\n");
        copy(p.jpeg, this);
        put("\nendstream\nendobj\n");
        StringBuilder content =
            new StringBuilder(
                "q " + num(w) + " 0 0 " + num(h) + " " + num(x) + " " + num(y) + " cm /I Do Q\n");
        for (Reader.Line l : p.lines) {
          if (l.text.isEmpty()) continue;
          double size = Math.max(.01, l.h * h * .78), width = l.w * w / l.text.length();
          content
              .append("BT /F 1 Tf 3 Tr ")
              .append(num(width))
              .append(" 0 0 ")
              .append(num(size))
              .append(" ")
              .append(num(x + l.x * w))
              .append(" ")
              .append(num(y + h * (1 - l.y - l.h * .83)))
              .append(" Tm <")
              .append(hex(l.text))
              .append("> Tj ET\n");
        }
        stream(id + 2, content.toString());
        id += 3;
      }
      long xref = pos;
      put("xref\n0 " + ref.length + "\n0000000000 65535 f \n");
      for (int i = 1; i < ref.length; i++)
        put(String.format(Locale.US, "%010d 00000 n \n", ref[i]));
      put("trailer\n<< /Size " + ref.length + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
      flush();
    }
  }

  static String xml(String s) {
    return s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;");
  }

  static void part(ZipOutputStream z, String name, String value) throws IOException {
    z.putNextEntry(new ZipEntry(name));
    z.write(
        ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" + value).getBytes(UTF_8));
    z.closeEntry();
  }

  static String column(int n) {
    return (n >= 26 ? column(n / 26 - 1) : "") + (char) ('A' + (n % 26));
  }

  static void office(OutputStream out, List<Page> pages, boolean sheet) throws IOException {
    String base = "http://schemas.openxmlformats.org/",
        rel = base + "officeDocument/2006/relationships",
        types = "application/vnd.openxmlformats-officedocument.",
        file = sheet ? "xl/workbook.xml" : "word/document.xml";
    String start =
        "<Relationships xmlns=\""
            + base
            + "package/2006/relationships\"><Relationship Id=\"rId1\" Type=\""
            + rel
            + "/";
    try (ZipOutputStream z = new ZipOutputStream(out)) {
      part(
          z,
          "[Content_Types].xml",
          "<Types xmlns=\""
              + base
              + "package/2006/content-types\"><Default Extension=\"rels\""
              + " ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default"
              + " Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/"
              + file
              + "\" ContentType=\""
              + types
              + (sheet ? "spreadsheetml.sheet" : "wordprocessingml.document")
              + ".main+xml\"/>"
              + (sheet
                  ? "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\""
                      + types
                      + "spreadsheetml.worksheet+xml\"/>"
                  : "")
              + "</Types>");
      part(z, "_rels/.rels", start + "officeDocument\" Target=\"" + file + "\"/></Relationships>");
      StringBuilder body = new StringBuilder();
      int n = 0;
      for (Page p : pages) {
        if (n > 0 && !sheet) body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>");
        for (String line : p.text.split("\n", -1)) {
          n++;
          if (sheet) {
            body.append("<row r=\"").append(n).append("\">");
            int j = 0;
            for (String cell : line.split("\\t| {2,}", -1)) {
              body.append("<c r=\"")
                  .append(column(j++))
                  .append(n)
                  .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                  .append(xml(cell))
                  .append("</t></is></c>");
            }
            body.append("</row>");
          } else
            body.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                .append(xml(line.replace("\t", "    ")))
                .append("</w:t></w:r></w:p>");
        }
        if (sheet) n++;
      }
      if (sheet) {
        String ns = " xmlns=\"" + base + "spreadsheetml/2006/main\"";
        part(
            z,
            file,
            "<workbook"
                + ns
                + " xmlns:r=\""
                + rel
                + "\"><sheets><sheet name=\"文字识别\" sheetId=\"1\""
                + " r:id=\"rId1\"/></sheets></workbook>");
        part(
            z,
            "xl/_rels/workbook.xml.rels",
            start + "worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
        part(
            z,
            "xl/worksheets/sheet1.xml",
            "<worksheet"
                + ns
                + "><cols><col min=\"1\" max=\"128\" width=\"22\""
                + " customWidth=\"1\"/></cols><sheetData>"
                + body
                + "</sheetData></worksheet>");
      } else
        part(
            z,
            file,
            "<w:document xmlns:w=\""
                + base
                + "wordprocessingml/2006/main\"><w:body>"
                + body
                + "<w:sectPr/></w:body></w:document>");
    }
  }

  // Page-image DOCX keeps the rendered shapes and spacing without requiring
  // recipients to install the same fonts, even for two occurrences of one glyph.
  static void pageWord(OutputStream out, List<Page> pages) throws IOException {
    try (ZipOutputStream z = new ZipOutputStream(out)) {
      String types = "http://schemas.openxmlformats.org/package/2006/content-types",
          pkg = "http://schemas.openxmlformats.org/package/2006/relationships",
          rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
          drawing = "http://schemas.openxmlformats.org/drawingml/2006/",
          pic = drawing + "picture";
      part(
          z,
          "[Content_Types].xml",
          "<Types xmlns=\""
              + types
              + "\"><Default Extension=\"rels\""
              + " ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default"
              + " Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"jpg\""
              + " ContentType=\"image/jpeg\"/><Override PartName=\"/word/document.xml\""
              + " ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>");
      part(
          z,
          "_rels/.rels",
          "<Relationships xmlns=\""
              + pkg
              + "\"><Relationship Id=\"rId1\" Type=\""
              + rel
              + "/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
      StringBuilder relationships = new StringBuilder("<Relationships xmlns=\"" + pkg + "\">");
      StringBuilder doc =
          new StringBuilder(
              "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
                  + " xmlns:r=\""
                  + rel
                  + "\" xmlns:wp=\""
                  + drawing
                  + "wordprocessingDrawing\" xmlns:a=\""
                  + drawing
                  + "main\" xmlns:pic=\""
                  + pic
                  + "\"><w:body>");
      int id = 0;
      for (Page p : pages) {
        id++;
        String image = "media/page" + id + ".jpg", rid = "rId" + id;
        z.putNextEntry(new ZipEntry("word/" + image));
        copy(p.jpeg, z);
        z.closeEntry();
        relationships.append(
            "<Relationship Id=\""
                + rid
                + "\" Type=\""
                + rel
                + "/image\" Target=\""
                + image
                + "\"/>");
        double scale = Math.min(7080000.0 / p.w, 10000000.0 / p.h);
        String wh = "cx=\"" + Math.round(scale * p.w) + "\" cy=\"" + Math.round(scale * p.h) + "\"";
        doc.append(
            "<w:p><w:pPr>"
                + (id == 1 ? "" : "<w:pageBreakBefore/>")
                + "<w:spacing w:before=\"0\" w:after=\"0\"/><w:jc w:val=\"center\"/><w:rPr><w:sz"
                + " w:val=\"2\"/></w:rPr></w:pPr><w:r><w:rPr><w:sz"
                + " w:val=\"2\"/></w:rPr><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\""
                + " distR=\"0\"><wp:extent "
                + wh
                + "/><wp:docPr id=\""
                + id
                + "\" name=\"页面 "
                + id
                + "\"/>"
                + "<a:graphic><a:graphicData uri=\""
                + pic
                + "\"><pic:pic><pic:nvPicPr><pic:cNvPr id=\""
                + id
                + "\" name=\"第 "
                + id
                + " 页\"/><pic:cNvPicPr/></pic:nvPicPr>"
                + "<pic:blipFill><a:blip r:embed=\""
                + rid
                + "\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>"
                + "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext "
                + wh
                + "/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>"
                + "</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>");
      }
      doc.append(
          "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"380\" w:bottom=\"380\""
              + " w:left=\"350\" w:right=\"350\" w:header=\"0\" w:footer=\"0\""
              + " w:gutter=\"0\"/><w:vAlign w:val=\"center\"/></w:sectPr></w:body></w:document>");
      part(z, "word/_rels/document.xml.rels", relationships.append("</Relationships>").toString());
      part(z, "word/document.xml", doc.toString());
    }
  }

  static void write(File f, List<Page> pages, String type, boolean a4) throws IOException {
    if (pages.isEmpty()) throw new IOException("没有可导出的页面");
    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(f))) {
      if (type.equals("pdf")) new Pdf(out, pages.size()).make(pages, a4);
      else if (type.equals("pageword")) pageWord(out, pages);
      else if (type.equals("docx") || type.equals("xlsx")) office(out, pages, type.equals("xlsx"));
      else if (type.equals("jpg")) copy(pages.get(0).jpeg, out);
      else if (type.equals("zip")) {
        try (ZipOutputStream z = new ZipOutputStream(out)) {
          int i = 0;
          for (Page p : pages) {
            z.putNextEntry(new ZipEntry(String.format(Locale.US, "%03d.jpg", ++i)));
            copy(p.jpeg, z);
            z.closeEntry();
          }
        }
      } else {
        int n = 0;
        for (Page p : pages) {
          if (n++ > 0) out.write("\n\n".getBytes(UTF_8));
          out.write(p.text.getBytes(UTF_8));
        }
      }
    }
  }
}
