package io.qingye.scan;

import android.content.*;
import android.net.Uri;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.*;
import java.util.*;

final class InkInput {
  final Main a;
  final ArrayList<Ink.Source> sources = new ArrayList<>();
  private final Library.Doc tmp = new Library.Doc();
  private final ArrayList<Integer> positions = new ArrayList<>();
  private int chars;

  InkInput(Main main) {
    a = main;
  }

  void add(Ink.Source source) throws IOException {
    chars += source.text.length();
    if (chars > 260000 || sources.size() >= 300) throw new IOException("文件内容较多，请分批导入");
    sources.add(source);
  }

  void pending() throws IOException {
    positions.add(sources.size());
    add(new Ink.Source(""));
  }

  void file(File f) throws Exception {
    byte[] head = new byte[1024];
    int n;
    try (InputStream in = new FileInputStream(f)) {
      n = in.read(head);
    }
    if (n < 4) throw new IOException("无法读取空文件");
    boolean binary = head[0] == (byte) 0xd0 && head[1] == (byte) 0xcf;
    if (binary || (head[0] == 'P' && head[1] == 'K')) {
      String text = binary ? WordText.doc(f) : WordText.docx(f);
      if (text.trim().isEmpty()) throw new IOException("Word 未读到正文。如文中只有插图，请先另存为 PDF 再导入");
      for (String s : text.trim().split("\f", -1))
        add(new Ink.Source(s.replaceAll("^\\n+|\\n+$", "")));
    } else if (new String(head, 0, n, "ISO-8859-1").contains("%PDF-")) {
      pdf(f);
    } else {
      a.lib.readFile(tmp, f, false, a.smart);
      pending();
    }
  }

  // Preserve each horizontal line's normalized extent when PDF reading order and
  // extracted text agree. Other layouts stay available as editable flowing text.
  static final class Positioned extends PDFTextStripper {
    final ArrayList<Reader.Line> boxes = new ArrayList<>();
    boolean valid = true;

    Positioned() throws IOException {
      setSortByPosition(true);
      setLineSeparator("\n");
    }

    @Override
    protected void writeString(String run, List<com.tom_roush.pdfbox.text.TextPosition> chars)
        throws IOException {
      super.writeString(run, chars);
      if (!valid || run.trim().isEmpty()) return;
      for (com.tom_roush.pdfbox.text.TextPosition ch : chars) {
        float pw = ch.getPageWidth(), ph = ch.getPageHeight();
        float h = Math.max(ch.getHeightDir(), ch.getYScale()) / ph;
        float x = ch.getXDirAdj() / pw,
            y = ch.getYDirAdj() / ph - h * .82f,
            w = ch.getWidthDirAdj() / pw;
        if (!(h > 0 && h < .5f && w >= 0 && x >= 0 && x < 1 && y > -.1f && y < 1)
            || ch.getDir() != 0) {
          valid = false;
          return;
        }
        Reader.Line prev = boxes.isEmpty() ? null : boxes.get(boxes.size() - 1);
        if (prev == null
            || Math.abs(prev.y + .82f * prev.h - (y + .82f * h)) > .4f * Math.max(h, prev.h)) {
          boxes.add(new Reader.Line(x, y, w, h, ""));
        } else {
          float right = Math.max(prev.x + prev.w, x + w);
          prev.x = Math.min(x, prev.x);
          prev.w = right - prev.x;
          prev.y = Math.min(y, prev.y);
          prev.h = Math.max(h, prev.h);
        }
      }
    }

    Ink.Source page(PDDocument doc, int i) throws IOException {
      boxes.clear();
      valid = true;
      setStartPage(i);
      setEndPage(i);
      String text = getText(doc).trim();
      if (text.indexOf('\ufffd') >= 0 || text.indexOf(0) >= 0) text = "";
      Ink.Source result = new Ink.Source(text);
      String[] lines = result.text.split("\n", -1);
      if (valid && lines.length == boxes.size()) {
        for (int j = 0; j < lines.length; j++) {
          Reader.Line line = boxes.get(j);
          if (!(line.w > 0 && line.w <= 1.1f)) {
            result.boxes.clear();
            break;
          }
          line.text = lines[j];
          result.boxes.add(line);
        }
      }
      return result;
    }
  }

  // Use a real text layer first. A mixed file may need OCR on just a few pages.
  private void pdf(File f) throws Exception {
    ArrayList<Ink.Source> texts = new ArrayList<>();
    boolean scan = false;
    try (PDDocument doc = PdfTools.open(a, f)) {
      if (doc.isEncrypted()) throw new IOException("请另存为无密码 PDF 后导入");
      int count = doc.getNumberOfPages();
      if (count < 1 || count + sources.size() > 300) throw new IOException("请选择 1 到 300 页的 PDF");
      Positioned stripper = new Positioned();
      int total = 0;
      for (int j = 1; j <= count; j++) {
        Ink.Source t;
        try {
          t = stripper.page(doc, j);
        } catch (IOException | RuntimeException ex) {
          t = new Ink.Source("");
        }
        if (t.text.isEmpty()) scan = true;
        total += t.text.length();
        if (total > 260000) throw new IOException("PDF 内容较多，请拆分后导入");
        texts.add(t);
      }
    } catch (com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException encrypted) {
      throw new IOException("请先另存一份无密码的 PDF");
    }
    if (!scan) {
      for (Ink.Source t : texts) add(t);
      return;
    }
    Library.Doc rendered = new Library.Doc();
    try {
      a.lib.readFile(rendered, f, true, false);
      if (rendered.pages.size() != texts.size()) throw new IOException("PDF 页数读取异常");
      for (int i = 0; i < texts.size(); i++) {
        if (texts.get(i).text.isEmpty()) {
          a.lib.duplicate(rendered, tmp, rendered.pages.get(i));
          pending();
        } else add(texts.get(i));
      }
    } finally {
      a.lib.delete(rendered);
    }
  }

  void finish() throws Exception {
    if (!tmp.pages.isEmpty()) {
      a.lib.ocr(tmp, tmp.pages, true, false);
      for (int i = 0; i < positions.size(); i++) {
        Ink.Source s = new Ink.Source(tmp.pages.get(i));
        chars += s.text.length();
        sources.set(positions.get(i), s);
      }
    }
    if (chars > 260000) throw new IOException("内容较多，请分批导入");
    for (Ink.Source s : sources) if (!s.text.trim().isEmpty()) return;
    throw new IOException("未读到可转换的文字，请换一张清晰图片，或使用粘贴文字");
  }

  void close() {
    a.lib.delete(tmp);
  }

  void existing(boolean all) throws Exception {
    try {
      for (Library.Page p : a.doc.pages)
        if (all || p == a.current()) {
          if (p.text.trim().isEmpty()) {
            a.lib.duplicate(a.doc, tmp, p);
            pending();
          } else add(new Ink.Source(p));
        }
      finish();
    } finally {
      close();
    }
  }

  void uris(List<Uri> uris) throws Exception {
    try {
      for (Uri uri : uris) {
        File tmpFile = File.createTempFile("ink-", ".bin", a.getCacheDir());
        try {
          try (InputStream in = a.getContentResolver().openInputStream(uri);
              OutputStream out = new FileOutputStream(tmpFile)) {
            if (in == null) throw new IOException("文件无法打开");
            Exports.transfer(in, out);
          }
          file(tmpFile);
        } finally {
          tmpFile.delete();
        }
      }
      finish();
    } finally {
      close();
    }
  }
}
