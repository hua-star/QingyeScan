package io.qingye.scan;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

public class Check {
  public static void main(String[] args) throws Exception {
    int[] linesTest = new int[640 * 880];
    Arrays.fill(linesTest, 0xffb8b8b8);
    for (int x = 38; x < 602; x++) linesTest[536 * 640 + x] = 0xff171717;
    boolean[] kept = DocumentTone.strokes(linesTest, 640, 880);
    DocumentTone.enhance(linesTest, 640, 880);
    DocumentTone.clean(linesTest, 640, 880, kept);
    for (int x = 38; x < 602; x++)
      if (Vision.gray(linesTest[536 * 640 + x]) > 90) throw new Error("broken rule");
    // Test the same offline grid that ships in the APK on a portrait sheet.
    BufferedImage photo = new BufferedImage(768, 1024, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = photo.createGraphics();
    g.setPaint(
        new GradientPaint(0, 0, new Color(141, 145, 150), 768, 1024, new Color(216, 218, 222)));
    g.fillRect(0, 0, 768, 1024);
    g.setColor(Color.BLACK);
    g.setFont(new Font("Microsoft YaHei", Font.PLAIN, 21));
    for (int y = 90; y <= 942; y += 38) g.drawString("清晰度与弯曲文档扫描测试  TEST  2026   订单", 80, y);
    g.setColor(new Color(176, 80, 87));
    g.setStroke(new BasicStroke(6));
    g.drawOval(560, 700, 120, 120);
    g.dispose();
    ImageIO.write(photo, "jpg", new File("build/testing/portrait.jpg"));
    int[] raw = photo.getRGB(0, 0, 768, 1024, null, 0, 768);
    if (!DocumentTone.photograph(raw, 768, 1024)) throw new Error("photo dispatch");
    try (PageGrid model = new PageGrid("assets/page-grid.onnx")) {
      float[] grid = model.predict(raw, 768, 1024);
      ScanPage page = ScanPage.flatten(raw, 768, 1024, grid, 2048);
      if (page == null || page.h <= 1024) throw new Error("grid rejected");
      int reds = 0, whites = 0, blacks = 0;
      for (int c : page.pixels) {
        if ((c >> 16 & 255) - (c >> 8 & 255) > 70) reds++;
        if (Vision.gray(c) < 80) blacks++;
        if (Vision.gray(c) > 250) whites++;
      }
      if (reds < 500 || whites < page.pixels.length * .65 || blacks < 4000)
        throw new Error("tone " + reds + " " + whites + " " + blacks);
      grid[0] = Float.NaN;
      if (PageGrid.valid(grid)) throw new Error("invalid grid accepted");
      System.out.println("Portrait scan, shading, stamp, grid validation OK");
    }
    BufferedImage sheet = new BufferedImage(1100, 800, BufferedImage.TYPE_INT_RGB);
    Graphics2D a = sheet.createGraphics();
    a.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    a.setColor(Color.WHITE);
    a.fillRect(0, 0, 1100, 800);
    a.setColor(Color.BLACK);
    a.setFont(new Font("Microsoft YaHei", Font.PLAIN, 54));
    a.drawString("青页扫描  文档测试", 70, 105);
    a.setFont(new Font("Microsoft YaHei", Font.PLAIN, 38));
    a.drawString("离线文字识别", 70, 227);
    a.drawString("Office scan 2026", 70, 344);
    a.drawString("项目", 70, 495);
    a.drawString("数量", 550, 495);
    a.drawString("金额", 870, 495);
    a.drawString("钢笔", 70, 610);
    a.drawString("120", 550, 610);
    a.drawString("365.00", 870, 610);
    a.drawString("文件夹", 70, 725);
    a.drawString("85", 550, 725);
    a.drawString("270.00", 870, 725);
    a.dispose();
    ImageIO.write(sheet, "jpg", new File("sample.jpg"));
    int[] test = sheet.getRGB(0, 0, 1100, 800, null, 0, 1100);
    int[] img = new int[1400 * 1000];
    Arrays.fill(img, 0xff333333);
    for (int i = 0; i < 800; i++)
      System.arraycopy(test, i * 1100, img, (i + 100) * 1400 + 150, 1100);
    float[] q = Vision.detect(img, 1400, 1000);
    System.out.println(Arrays.toString(q));
    if (Math.abs(q[0] - .107) > .02 || Math.abs(q[5] - .9) > .02) throw new Error("corners");
    int[] corrected = Vision.warp(img, 1400, 1000, q, 1100, 800);
    Vision.filter(corrected, 1100, 800, 1);
    try (Reader o =
        new Reader("assets/ch_PP-OCRv4_det_infer.onnx", "assets/ch_PP-OCRv4_rec_infer.onnx")) {
      System.out.println("dictionary " + o.words.length);
      java.util.List<Reader.Line> lines = o.read(corrected, 1100, 800);
      String s = Reader.asText(lines);
      System.out.println(s);
      if (!(s.contains("文字识别") && s.contains("2026") && s.contains("365"))) throw new Error("ocr");
      Exports.Page page = new Exports.Page(new File("sample.jpg"), 1100, 800, s, lines);
      for (String ext : new String[] {"pdf", "docx", "xlsx", "zip", "txt", "jpg"})
        Exports.write(new File("test." + ext), Arrays.asList(page, page), ext, true);
    }
  }
}
