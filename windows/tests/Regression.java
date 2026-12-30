package io.qingye.scan;

import java.nio.file.*;
import java.util.*;

// Run with paths to the packaged assets, original open test images, DOC files and a local output
// directory.
// Test media and generated results are never bundled with the app.
class Regression {
  public static void main(String[] args) throws Exception {
    Desktop.assets = Path.of(args[0]);
    Path root = Path.of(args[1]),
        docs = Path.of(args[2]),
        out = Files.createDirectories(Path.of(args[3]));
    for (String n : new String[] {"simple.doc", "input.docx"}) {
      var file = docs.resolve(n).toFile();
      String word = WordImport.read(file);
      DesktopCheck.verify(
          !word.isBlank() && !Desktop.load(new java.io.File[] {file}).isEmpty(), "Word failed");
      System.out.println(n + " length " + word.length());
    }
    DesktopCheck.verify(
        Desktop.load(new java.io.File[] {docs.resolve("mixed.docx").toFile()}).size() == 6,
        "Image DOCX");
    System.out.println("Image-only DOCX: 6 pages");
    int passed = 0, i = 0;
    var fonts = new PrintMatch.Fonts();
    try (Reader reader = Desktop.reader()) {
      for (String[] sample : cases) {
        i++;
        var file = root.resolve(sample[0]);
        byte[] original = Files.readAllBytes(file);
        var b = Desktop.load(new java.io.File[] {file.toFile()}).get(0).image;
        var targets = PhotoEditor.detect(b, reader);
        var line = targets.stream().filter(v -> v.text().equals(sample[1])).findFirst();
        if (line.isEmpty()) {
          System.out.println(sample[0] + " missed");
          continue;
        }
        String value =
            DesktopCheck.testPatch(
                b,
                PhotoEditor.padded(line.get()),
                sample[1],
                sample[2],
                fonts,
                reader,
                out.resolve(i + ".png"));
        DesktopCheck.verify(
            Arrays.equals(original, Files.readAllBytes(file)), "Original file changed");
        System.out.println(i + " " + sample[0] + " " + sample[2] + " -> " + value);
        if (sample[2].equals(value)) passed++;
      }
    }
    System.out.println("OCR round trip " + passed + "/" + i);
    DesktopCheck.verify(passed == i, "OCR mismatch");
  }

  static final String[][] cases = {
    {"11.jpg", "纯臻营养护发素", "纯臻营养护发乳"},
    {"00059985.jpg", "小学数学第八册第三单元测试题", "小学数学第三册第八单元练习题"},
    {"00009282.jpg", "洗涤说明", "洗护说明"},
    {"test_without_det.jpg", "在中国作家协会第三届儿童文学", "在中国作家协会第五届儿童文学"},
    {"word_2.jpg", "汉阳鹦鹉家居建材市场E区25-26号", "汉阳鹦鹉家居建材市场B区25-26号"},
    {"en.jpg", "3MovieShotsDataset", "3MovieShotsSamples"},
    {"issue_170.png", "TEST", "TEXT"},
    {"issue_170.png", "TEST", "SETS"}
  };
}
