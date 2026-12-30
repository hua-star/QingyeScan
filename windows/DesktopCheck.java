package io.qingye.scan;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.zip.*;
import javax.imageio.ImageIO;

final class DesktopCheck {
  static void verify(boolean ok, String error) throws IOException {
    if (!ok) throw new IOException(error);
  }

  static void word(Path file, String payload) throws IOException {
    try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(file))) {
      out.putNextEntry(new ZipEntry("word/document.xml"));
      out.write(payload.getBytes(StandardCharsets.UTF_8));
      out.closeEntry();
    }
  }

  static void run() throws Exception {
    Path tmp = Files.createTempDirectory("qingye-qa-");
    try {
      Path f = tmp.resolve("sample.docx");
      word(
          f,
          "<w:document"
              + " xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body><w:p><w:r><w:t>青页扫描</w:t><w:br"
              + " w:type=\"page\"/><w:t>第二页</w:t></w:r><w:del><w:t>删除</w:t></w:del></w:p></w:body></w:document>");
      var pages = Desktop.load(new File[] {f.toFile()});
      verify(
          pages.size() == 2 && pages.get(0).text.equals("青页扫描") && pages.get(1).text.equals("第二页"),
          "Word page break / text");
      verify(Desktop.hand(WordImport.read(f.toFile()), 0, 2, 1).size() == 2, "Word to handwriting");
      word(f, "<!DOCTYPE test><test/>");
      try {
        WordImport.read(f.toFile());
        throw new AssertionError("DOCTYPE accepted");
      } catch (IOException | javax.xml.stream.XMLStreamException expected) {
      }
      BufferedImage b = Desktop.white(780, 250);
      Graphics2D g = b.createGraphics();
      PrintMatch.hints(g);
      g.setFont(new Font(Desktop.UI_FONT, Font.PLAIN, 64));
      g.setColor(new Color(0x105448));
      g.drawString("ABC123", 60, 130);
      g.dispose();
      var fonts = new PrintMatch.Fonts();
      try (Reader reader = Desktop.reader()) {
        var detections = PhotoEditor.detect(b, reader);
        verify(!detections.isEmpty(), "No OCR regions");
        testPatch(
            b,
            new Rectangle(40, 47, 390, 110),
            "ABC123",
            "AB1233",
            fonts,
            reader,
            tmp.resolve("changed.png"));
      }
      System.out.println(
          "PASS DOCX pagination, deleted runs, DTD rejection, Word to handwriting, matching, edit,"
              + " PNG and undo");
    } finally {
      try (var files = Files.list(tmp)) {
        for (Path p : files.toList()) Files.deleteIfExists(p);
      }
      Files.deleteIfExists(tmp);
    }
  }

  static String testPatch(
      BufferedImage source,
      Rectangle selection,
      String text,
      String newText,
      PrintMatch.Fonts fonts,
      Reader reader,
      Path output)
      throws Exception {
    int w = source.getWidth(), h = source.getHeight();
    int[] before = Desktop.pixels(source);
    var session = new PhotoEditor.Session(source);
    var patch = new LetterPatch(session.image, selection);
    var match = new PrintMatch(fonts, patch, text);
    var preview = match.render(newText);
    session.apply(patch, preview, newText);
    Desktop.write(List.of(new Desktop.Page("edit", session.image)), output, "png");
    int[] after = Desktop.pixels(ImageIO.read(output.toFile()));
    int changed = 0;
    Rectangle box = patch.area;
    for (int i = 0; i < after.length; i++)
      if (before[i] != after[i]) {
        changed++;
        verify(box.contains(i % w, i / w), "Changed outside selection");
      }
    verify(
        changed > 10 && Arrays.equals(before, Desktop.pixels(source)),
        "Source mutation or no edit");
    verify(
        Arrays.equals(
            Desktop.pixels(preview),
            session.image.getRGB(box.x, box.y, box.width, box.height, null, 0, box.width)),
        "Preview mismatch");
    String actual =
        reader.readLine(
            after, w, h, new Reader.Box(box.x, box.y, box.x + box.width, box.y + box.height));
    session.undo();
    verify(Arrays.equals(before, Desktop.pixels(session.image)), "Undo mismatch");
    return actual.replace(" ", "");
  }
}
