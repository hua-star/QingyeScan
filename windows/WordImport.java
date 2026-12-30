package io.qingye.scan;

import java.awt.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.List;
import java.util.zip.*;
import javax.xml.stream.*;

// Read body text only. Never resolve external relations or execute embedded content.
final class WordImport {
  private static final int MAX_XML = 12 * 1024 * 1024, MAX_DOC = 24 * 1024 * 1024;

  static String read(File file) throws Exception {
    List<String> pictures = new ArrayList<>();
    String raw = body(file, pictures);
    if (!raw.isBlank()) return raw;
    List<Desktop.Page> pages = images(file, pictures, 92000000);
    Desktop.recognize(pages, true);
    String text = String.join("\f", pages.stream().map(p -> p.text).toList());
    if (text.isBlank()) throw new IOException("图片中没有识别到文字");
    return text;
  }

  static String body(File file, List<String> pictures) throws Exception {
    String raw =
        file.getName().toLowerCase(Locale.ROOT).endsWith(".docx")
            ? docx(file, pictures)
            : doc(file);
    if (raw.length() > 260000) throw new IOException("正文超过 26 万字符，请分段导入");
    return raw.strip();
  }

  static XMLInputFactory parser() {
    XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    factory.setXMLResolver(
        (a, b, c, d) -> {
          throw new XMLStreamException("不读取外部内容");
        });
    return factory;
  }

  static List<Desktop.Page> images(File file, List<String> ids, long budget) throws Exception {
    if (ids.isEmpty()) throw new IOException("Word 中没有可读正文或内嵌图片");
    if (ids.size() > 120) throw new IOException("图片过多，请拆分后导入");
    try (ZipFile z = new ZipFile(file)) {
      var rel = z.getEntry("word/_rels/document.xml.rels");
      if (rel == null || rel.getSize() > MAX_XML) throw new IOException("无法读取 Word 图片关系");
      Map<String, String> refs = new HashMap<>();
      try (InputStream in = z.getInputStream(rel)) {
        var r =
            parser().createXMLStreamReader(new ByteArrayInputStream(in.readNBytes(MAX_XML + 1)));
        try {
          while (r.hasNext()) {
            int event = r.next();
            if (event == XMLStreamConstants.DTD) throw new IOException("不支持 DTD");
            if (event != XMLStreamConstants.START_ELEMENT
                || !"Relationship".equals(r.getLocalName())) continue;
            String target = r.getAttributeValue(null, "Target");
            if (target != null
                && target.matches("media/[^/\\\\]+")
                && !"External".equalsIgnoreCase(r.getAttributeValue(null, "TargetMode")))
              refs.put(r.getAttributeValue(null, "Id"), "word/" + target);
          }
        } finally {
          r.close();
        }
      }
      List<Desktop.Page> pages = new ArrayList<>();
      for (String id : ids) {
        var entry = z.getEntry(refs.getOrDefault(id, ""));
        if (entry == null || entry.getSize() > MAX_DOC)
          throw new IOException("不支持链接或过大的图片，请另存为 PDF");
        try (InputStream in = z.getInputStream(entry);
            var data = new javax.imageio.stream.MemoryCacheImageInputStream(in)) {
          var readers = javax.imageio.ImageIO.getImageReaders(data);
          if (!readers.hasNext()) throw new IOException("不支持此图片格式，请另存为 PDF");
          var dec = readers.next();
          try {
            dec.setInput(data);
            if ((long) dec.getWidth(0) * dec.getHeight(0) > 30000000)
              throw new IOException("图片分辨率过大");
            var image = Desktop.fit(dec.read(0));
            budget -= (long) image.getHeight() * image.getWidth();
            if (budget < 0) throw new IOException("图片过多，请分批导入");
            pages.add(new Desktop.Page(file.getName() + " · " + (pages.size() + 1), image));
          } finally {
            dec.dispose();
          }
        }
      }
      return pages;
    }
  }

  static String docx(File f, List<String> pictures) throws Exception {
    XMLInputFactory factory = parser();
    try (ZipFile z = new ZipFile(f)) {
      ZipEntry entry = z.getEntry("word/document.xml");
      if (entry == null) throw new IOException("请选择有效的 DOCX 文件");
      if (entry.getSize() < 1 || entry.getSize() > MAX_XML)
        throw new IOException("Word 正文过大，请拆分后导入");
      byte[] input;
      try (InputStream in = z.getInputStream(entry)) {
        input = in.readNBytes(MAX_XML + 1);
      }
      if (input.length > MAX_XML) throw new IOException("Word XML 超限");
      XMLStreamReader r = factory.createXMLStreamReader(new ByteArrayInputStream(input));
      StringBuilder s = new StringBuilder();
      int skip = 0, depth = 0;
      try {
        while (r.hasNext()) {
          int ev = r.next();
          if (ev == XMLStreamConstants.DTD) throw new IOException("不支持包含 DTD 的文件");
          boolean open = ev == XMLStreamConstants.START_ELEMENT;
          if (!open && ev != XMLStreamConstants.END_ELEMENT) continue;
          depth += open ? 1 : -1;
          if (depth > 192) throw new IOException("文档层次过深");
          if (skip > 0) {
            skip += open ? 1 : -1;
            continue;
          }
          String name = r.getLocalName(), ns = r.getNamespaceURI();
          if (open && name.equals("Fallback")) {
            skip = 1;
            continue;
          }
          if (open && name.equals("blip"))
            for (int k = 0; k < r.getAttributeCount(); k++)
              if (r.getAttributeLocalName(k).equals("embed")) pictures.add(r.getAttributeValue(k));
          if (ns == null || !ns.contains("wordprocessingml")) continue;
          if (open)
            switch (name) {
              case "del", "moveFrom", "pPr", "rPr" -> skip = 1;
              case "t" -> {
                s.append(r.getElementText());
                depth--;
              }
              case "tab" -> s.append('\t');
              case "cr" -> s.append('\n');
              case "br" -> s.append("page".equals(r.getAttributeValue(ns, "type")) ? '\f' : '\n');
              case "noBreakHyphen" -> s.append('-');
            }
          else
            switch (name) {
              case "p" -> {
                if (!ends(s, '\f')) s.append('\n');
              }
              case "tc" -> {
                if (ends(s, '\n')) s.setLength(s.length() - 1);
                s.append('\t');
              }
              case "tr" -> {
                if (ends(s, '\t')) s.setLength(s.length() - 1);
                s.append('\n');
              }
            }
        }
        return s.toString();
      } finally {
        r.close();
      }
    }
  }

  static List<Desktop.Page> layout(File file, long budget) throws Exception {
    List<String> pics = new ArrayList<>();
    String body = body(file, pics);
    if (body.isBlank()) return images(file, pics, budget);
    List<Desktop.Page> pages = new ArrayList<>();
    int w = 1240, h = 1754, x = 92, y = 120;
    Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 31);
    Graphics2D measure = Desktop.white(1, 1).createGraphics();
    FontMetrics metrics = measure.getFontMetrics(font);
    measure.dispose();
    Graphics2D g = null;
    Desktop.Page page = null;
    StringBuilder s = new StringBuilder();
    try {
      for (int cp : body.codePoints().toArray()) {
        if (cp == '\r') continue;
        if (cp == '\f') {
          y = h;
          continue;
        }
        String t = cp == '\t' ? "    " : Character.toString(cp);
        int step = metrics.stringWidth(t);
        if (x + step > w - 92) {
          x = 92;
          y += 50;
        }
        if (g == null || y > h - 86) {
          if (g != null) {
            g.dispose();
            page.text = s.toString().stripTrailing();
            s.setLength(0);
          }
          if ((long) (pages.size() + 1) * w * h > budget)
            throw new IOException("文档页数过多，请拆分后再打开，或在转手写中直接导入 Word 正文");
          page = new Desktop.Page(file.getName() + " · " + (pages.size() + 1), Desktop.white(w, h));
          pages.add(page);
          g = page.image.createGraphics();
          g.setFont(font);
          g.setColor(new Color(0x16191c));
          x = 92;
          y = 120;
          g.setRenderingHint(
              RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        }
        s.appendCodePoint(cp);
        if (cp == '\n') {
          x = 92;
          y += 50;
          continue;
        }
        g.drawString(t, x, y);
        x += step;
      }
      if (page != null) page.text = s.toString().stripTrailing();
      return pages;
    } finally {
      if (g != null) g.dispose();
    }
  }

  static boolean ends(StringBuilder t, char c) {
    return t.length() > 0 && t.charAt(t.length() - 1) == c;
  }

  // DOC 97-2003. Read just WordDocument and its piece table from the compound file.
  // Bound every chain by both input length and a visited bitmap, including mini streams.
  private final ByteBuffer raw;
  private final int block, sectors;
  private final int[] fat;
  private int[] miniFat;
  private ByteBuffer dir, mini;

  private static ByteBuffer le(byte[] bytes) {
    return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
  }

  private static void check(boolean ok) throws IOException {
    if (!ok) throw new IOException("无法读取此 DOC，建议用 Word 或 WPS 另存为 .docx 再导入");
  }

  private int offset(int id) throws IOException {
    check(id >= 0 && id < sectors);
    return (id + 1) * block;
  }

  private WordImport(File f) throws IOException {
    check(f.length() >= 512 && f.length() <= MAX_DOC);
    raw = le(new byte[(int) f.length()]);
    try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
      in.readFully(raw.array());
    }
    check(
        raw.getLong(0) == 0xe11ab1a1e011cfd0L
            && (raw.getShort(30) == 9 || raw.getShort(30) == 12)
            && raw.getShort(32) == 6);
    block = 1 << raw.getShort(30);
    sectors = raw.capacity() / block - 1;
    check(sectors > 0);
    fat = new int[sectors];
    Arrays.fill(fat, -1);
    int nf = raw.getInt(44), di = raw.getInt(68), pos = 76, stop = 512, n = 0;
    check(nf > 0 && nf <= sectors);
    for (int i = 0; i < nf && n < sectors; i++) {
      if (pos == stop) {
        pos = offset(di);
        stop = pos + block - 4;
        di = raw.getInt(stop);
      }
      int at = offset(raw.getInt(pos));
      pos += 4;
      for (int j = 0; j < block && n < sectors; j += 4) fat[n++] = raw.getInt(at + j);
    }
    dir = chain(raw.getInt(48), -1, false);
    check(dir.capacity() >= 128 && dir.get(66) == 5);
  }

  private ByteBuffer chain(int id, int length, boolean small) throws IOException {
    int unit = small ? 64 : block;
    int[] index = small ? miniFat : fat;
    ByteBuffer src = small ? mini : raw;
    check(length >= -1 && length <= raw.capacity());
    int cap = length < 0 ? Math.min(2 * 1024 * 1024, raw.capacity()) : length;
    byte[] data = new byte[cap];
    int n = 0;
    BitSet seen = new BitSet();
    while (id != -2 && n < cap) {
      check(id >= 0 && id < index.length && !seen.get(id));
      seen.set(id);
      int adr = small ? id * 64 : offset(id), len = Math.min(unit, cap - n);
      check(adr >= 0 && adr <= src.capacity() - len);
      System.arraycopy(src.array(), adr, data, n, len);
      n += len;
      id = index[id];
    }
    check(length < 0 || n == length);
    return le(n == cap ? data : Arrays.copyOf(data, n));
  }

  private ByteBuffer stream(String name) throws IOException {
    for (int p = 128; p + 128 <= dir.capacity(); p += 128) {
      if (dir.get(p + 66) != 2) continue;
      int size = dir.getShort(p + 64) - 2;
      if (size < 2
          || size > 62
          || !name.equalsIgnoreCase(new String(dir.array(), p, size, StandardCharsets.UTF_16LE)))
        continue;
      int n = dir.getInt(p + 120);
      check(n > 0);
      boolean small = n < 4096;
      if (small && mini == null) {
        int count = raw.getInt(64);
        check(count > 0 && count <= sectors);
        IntBuffer buf = chain(raw.getInt(60), count * block, false).asIntBuffer();
        miniFat = new int[buf.remaining()];
        buf.get(miniFat);
        check(dir.getInt(120) > 0);
        mini = chain(dir.getInt(116), dir.getInt(120), false);
      }
      return chain(dir.getInt(p + 116), n, small);
    }
    throw new IOException("此文件不含可读的 DOC 正文，请检查是否已加密");
  }

  private String text() throws IOException {
    ByteBuffer doc = stream("WordDocument");
    check(doc.capacity() >= 426 && (doc.getShort(0) & 65535) == 0xa5ec);
    int flags = doc.getShort(10);
    if ((flags & 0x100) != 0) throw new IOException("请先另存一份无密码的文档");
    int end = doc.getInt(76);
    check(end >= 0 && end < 2000000);
    ByteBuffer table = stream((flags & 512) != 0 ? "1Table" : "0Table");
    int p = doc.getInt(418), size = doc.getInt(422);
    check(p >= 0 && size >= 9 && p <= table.capacity() - size);
    int limit = p + size;
    while (p + 3 <= limit && table.get(p) == 1) p += 3 + (table.getShort(p + 1) & 65535);
    check(p + 5 <= limit && table.get(p) == 2);
    int bytes = table.getInt(p + 1);
    p += 5;
    check(bytes >= 4 && bytes <= limit - p && (bytes - 4) % 12 == 0);
    int count = (bytes - 4) / 12;
    StringBuilder out = new StringBuilder();
    boolean field = false;
    for (int i = 0; i < count; i++) {
      int cp = table.getInt(p + 4 * i), next = table.getInt(p + 4 * i + 4);
      if (cp >= end) break;
      check(cp >= 0 && next >= cp);
      int encoded = table.getInt(p + 4 * (count + 1) + 8 * i + 2);
      boolean compact = (encoded & 0x40000000) != 0;
      int addr = (encoded & 0x3fffffff) / (compact ? 2 : 1),
          len = (Math.min(end, next) - cp) * (compact ? 1 : 2);
      check(addr <= doc.capacity() - len);
      String piece =
          new String(
              doc.array(),
              addr,
              len,
              compact ? Charset.forName("windows-1252") : StandardCharsets.UTF_16LE);
      for (int j = 0; j < piece.length(); j++) {
        char ch = piece.charAt(j);
        if (ch == 19) field = true;
        else if (ch == 20 || ch == 21) field = false;
        else if (!field) {
          if (ch == '\r' || ch == 11) out.append('\n');
          else if (ch == 7) out.append('\t');
          else if (ch >= 32 || ch == '\f' || ch == '\t') out.append(ch);
        }
      }
    }
    return out.toString();
  }

  static String doc(File f) throws IOException {
    return new WordImport(f).text();
  }
}
