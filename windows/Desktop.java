package io.qingye.scan;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

public final class Desktop {
  static final boolean MAC = System.getProperty("os.name").startsWith("Mac"),
      WINDOWS = System.getProperty("os.name").startsWith("Windows");
  static final String UI_FONT = MAC ? "PingFang SC" : "Microsoft YaHei UI";
  static final Color GREEN = new Color(0x086451),
      PAPER = new Color(0xf2f6f4),
      INK = new Color(0x173d31);
  static Path assets;
  static final String[] styles = {"日常硬笔", "清劲行楷", "小赖圆体", "毛笔正楷", "洒脱行书", "速记草书"};
  static final String[] formats = {"PDF", "PNG", "JPG", "DOCX", "XLSX", "TXT", "ZIP"};
  final JFrame frame = new JFrame("青页扫描    " + Installation.VERSION);
  final DefaultListModel<Page> pages = new DefaultListModel<>();
  final JList<Page> list = new JList<>(pages);
  final JLabel status = new JLabel("本机处理   ·   打开图片、PDF 或 Word 开始工作");
  final JTextArea text = new JTextArea();
  final JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 6));
  final JComboBox<String> format = new JComboBox<>(formats);
  final Preview preview = new Preview();
  final JPanel root = new JPanel(new BorderLayout(0, 10));
  boolean busy;
  Page active;

  static final class Page {
    final String name;
    final BufferedImage original;
    BufferedImage image;
    String text = "";
    List<Reader.Line> lines = List.of();

    Page(String n, BufferedImage b) {
      image = original = b;
      name = n;
    }

    void replace(BufferedImage b) {
      image = b;
      lines = List.of();
      text = "";
    }

    public String toString() {
      return name;
    }
  }

  final class Preview extends JPanel {
    Preview() {
      setBackground(new Color(0xdce7e1));
    }

    protected void paintComponent(Graphics g) {
      super.paintComponent(g);
      Graphics2D a = (Graphics2D) g.create();
      a.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      int w = getWidth(), h = getHeight();
      if (active == null) {
        a.setColor(GREEN);
        a.setFont(getFont().deriveFont(Font.BOLD, 22f));
        center(a, "打开图片、PDF 或 Word", w, h / 2 - 10);
        a.setFont(getFont().deriveFont(14f));
        center(a, "也可以将文件拖到这里", w, h / 2 + 26);
      } else {
        BufferedImage b = active.image;
        double z = Math.min((w - 40.) / b.getWidth(), (h - 40.) / b.getHeight());
        int x = (int) (z * b.getWidth()), y = (int) (z * b.getHeight());
        a.setColor(new Color(0x2334493a, true));
        a.fillRect((w - x) / 2 + 3, (h - y) / 2 + 5, x, y);
        a.drawImage(b, (w - x) / 2, (h - y) / 2, x, y, Color.WHITE, null);
      }
      a.dispose();
    }

    void center(Graphics2D g, String s, int w, int y) {
      g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, y);
    }
  }

  static BufferedImage white(int w, int h) {
    BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = b.createGraphics();
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, w, h);
    g.dispose();
    return b;
  }

  static BufferedImage fit(BufferedImage b) throws Exception {
    if (b == null) throw new IOException("不支持的图片");
    double s = Math.min(1, 3000. / Math.max(b.getWidth(), b.getHeight()));
    BufferedImage out =
        new BufferedImage(
            Math.max(1, (int) (b.getWidth() * s)),
            Math.max(1, (int) (b.getHeight() * s)),
            b.getColorModel().hasAlpha()
                ? BufferedImage.TYPE_INT_ARGB
                : BufferedImage.TYPE_INT_RGB);
    if (s == 1 && b.getColorModel().hasAlpha()) return b;
    Graphics2D g = out.createGraphics();
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.drawImage(b, 0, 0, out.getWidth(), out.getHeight(), null);
    g.dispose();
    return out;
  }

  static List<Page> load(File[] files) throws Exception {
    List<Page> out = new ArrayList<>();
    long pixels = 0;
    for (File f : files) {
      String name = f.getName().toLowerCase(Locale.ROOT);
      if (name.endsWith(".docx") || name.endsWith(".doc")) {
        List<Page> added = WordImport.layout(f, 92000000 - pixels);
        for (Page p : added) pixels += (long) p.image.getWidth() * p.image.getHeight();
        out.addAll(added);
      } else if (name.endsWith(".pdf")) {
        try (var pdf = Loader.loadPDF(f)) {
          PDFRenderer renderer = new PDFRenderer(pdf);
          PDFTextStripper extract = new PDFTextStripper();
          for (int j = 0; j < pdf.getNumberOfPages(); j++) {
            var box = pdf.getPage(j).getCropBox();
            float edge = Math.max(box.getWidth(), box.getHeight());
            if (!(edge > 0)) throw new IOException("无法读取页面尺寸");
            BufferedImage b = fit(renderer.renderImage(j, Math.min(2.6f, 2800 / edge)));
            pixels += (long) b.getWidth() * b.getHeight();
            if (pixels > 92000000 || out.size() >= 120) throw new IOException("文档太大，请分批导入");
            Page p = new Page(f.getName() + " · " + (j + 1), b);
            extract.setStartPage(j + 1);
            extract.setEndPage(j + 1);
            p.text = extract.getText(pdf).strip();
            out.add(p);
          }
        }
      } else {
        BufferedImage b = fit(ImageIO.read(f));
        pixels += (long) b.getWidth() * b.getHeight();
        if (pixels > 92000000 || out.size() >= 120) throw new IOException("图片太多，请分批导入");
        out.add(new Page(f.getName(), b));
      }
    }
    return out;
  }

  static int[] pixels(BufferedImage b) {
    return b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth());
  }

  static String asset(String name) {
    return assets.resolve(name).toString();
  }

  static BufferedImage enhance(BufferedImage b, int mode) throws Exception {
    int w = b.getWidth(), h = b.getHeight();
    int[] px = pixels(opaque(b));
    if (mode == 1 && Math.min(w, h) > 200) {
      if (h > w && DocumentTone.paperPhoto(px, w, h)) {
        try (PageGrid grid = new PageGrid(asset("page-grid.onnx"))) {
          ScanPage page = ScanPage.flatten(px, w, h, grid.predict(px, w, h), 3300);
          if (page != null) {
            BufferedImage out = white(page.w, page.h);
            out.setRGB(0, 0, page.w, page.h, page.pixels, 0, page.w);
            return out;
          }
        }
      }
      float[] q = Vision.detect(px, w, h);
      if (!Arrays.equals(q, Vision.full())) {
        int nw =
            Math.max(2, (int) Math.max(Vision.side(q, 0, 2, w, h), Vision.side(q, 6, 4, w, h)));
        int nh =
            Math.max(2, (int) Math.max(Vision.side(q, 0, 6, w, h), Vision.side(q, 2, 4, w, h)));
        px = Vision.warp(px, w, h, q, nw, nh);
        w = nw;
        h = nh;
      }
    }
    Vision.filter(px, w, h, mode);
    BufferedImage out = white(w, h);
    out.setRGB(0, 0, w, h, px, 0, w);
    return out;
  }

  static void recognize(List<Page> pages, boolean force) throws Exception {
    try (Reader r =
        new Reader(asset("ch_PP-OCRv4_det_infer.onnx"), asset("ch_PP-OCRv4_rec_infer.onnx"))) {
      for (Page p : pages)
        if (force || p.text.isBlank()) {
          p.lines = r.read(pixels(opaque(p.image)), p.image.getWidth(), p.image.getHeight());
          p.text = Reader.asText(p.lines);
        }
    }
  }

  static List<Page> hand(String s, int style) throws Exception {
    return hand(s, style, 0, 1);
  }

  static List<Page> hand(String s, int style, int paper, int size) throws Exception {
    int em = new int[] {44, 54, 64, 72}[size], pitch = em + 6, line = paper == 2 ? pitch : em + 34;
    Font font =
        Font.createFont(Font.TRUETYPE_FONT, assets.resolve("ink" + style + ".ttf").toFile())
            .deriveFont((float) em);
    Font other = new Font("SansSerif", Font.PLAIN, em - 2);
    int margin = (1654 - (1450 / pitch) * pitch) / 2;
    int x = margin, y = 0;
    List<Page> out = new ArrayList<>();
    Random rng = new Random();
    Graphics2D g = null;
    StringBuilder body = new StringBuilder();
    try {
      for (int cp : s.codePoints().toArray()) {
        if (cp == '\r') continue;
        if (cp == '\f') {
          y = 2400;
          continue;
        }
        if (cp == '\n' || x + pitch > 1654 - margin) {
          x = margin;
          y += line;
          if (cp == '\n') {
            body.append('\n');
            continue;
          }
        }
        if (g == null || y > 2240) {
          if (g != null) {
            g.dispose();
            out.get(out.size() - 1).text = body.toString().stripTrailing();
            body.setLength(0);
          }
          if (out.size() >= 20) throw new IOException("手写稿请分段生成");
          BufferedImage b = white(1654, 2339);
          out.add(new Page("手写稿 " + (out.size() + 1), b));
          g = b.createGraphics();
          PrintMatch.hints(g);
          g.setRenderingHint(
              RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
          g.setColor(new Color(0xcad9dc));
          int start = 94, end = start + ((2240 - start) / line) * line;
          if (paper != 1)
            for (int j = start; j <= end; j += line) g.drawLine(margin, j, 1654 - margin, j);
          if (paper == 2)
            for (int j = margin; j <= 1654 - margin; j += pitch) g.drawLine(j, start, j, end);
          x = margin;
          y = start + line - Math.round(em * .19f);
        }
        body.appendCodePoint(cp);
        Graphics2D a = (Graphics2D) g.create();
        a.setFont(font.canDisplay(cp) ? font : other);
        int advance =
            cp < 128 && paper != 2 ? Math.max(15, a.getFontMetrics().charWidth(cp)) : pitch;
        a.translate(
            x + (advance - a.getFontMetrics().charWidth(cp)) / 2 + rng.nextInt(5) - 2,
            y + rng.nextInt(5) - 2);
        a.rotate((rng.nextDouble() - .5) * .11);
        a.scale(.95 + rng.nextDouble() * .1, .96 + rng.nextDouble() * .08);
        a.setColor(new Color(20, 43, 76 + rng.nextInt(18)));
        a.drawString(Character.toString(cp), 0, 0);
        x += advance;
        a.dispose();
      }
      if (!out.isEmpty()) out.get(out.size() - 1).text = body.toString().stripTrailing();
      return out;
    } finally {
      if (g != null) g.dispose();
    }
  }

  static void write(List<Page> pages, Path file, String kind) throws Exception {
    Path temp = Files.createTempDirectory("qingye-");
    try {
      if (kind.equals("png") || kind.equals("jpg")) {
        if (!ImageIO.write(
            kind.equals("jpg") ? opaque(pages.get(0).image) : pages.get(0).image,
            kind,
            file.toFile())) throw new IOException("编码失败");
        return;
      }
      if (List.of("docx", "xlsx", "txt").contains(kind)) recognize(pages, false);
      List<Exports.Page> records = new ArrayList<>();
      int i = 0;
      for (Page p : pages) {
        BufferedImage b = p.image;
        File jpg = temp.resolve(++i + ".jpg").toFile();
        ImageIO.write(opaque(b), "jpg", jpg);
        List<Reader.Line> lines = p.text.isBlank() ? List.of() : p.lines;
        if (!p.text.isBlank() && !Reader.asText(lines).equals(p.text)) {
          lines = new ArrayList<>();
          String[] rows = p.text.split("\n");
          for (int j = 0; j < rows.length; j++)
            lines.add(
                new Reader.Line(
                    .04f,
                    .04f + j * .92f / rows.length,
                    .92f,
                    Math.min(.035f, .9f / rows.length),
                    rows[j]));
        }
        records.add(new Exports.Page(jpg, b.getWidth(), b.getHeight(), p.text, lines));
      }
      Exports.write(file.toFile(), records, kind, true);
    } finally {
      try (var files = Files.list(temp)) {
        for (Path p : files.toList()) Files.deleteIfExists(p);
      }
      Files.deleteIfExists(temp);
    }
  }

  void sync() {
    if (active != null) active.text = text.getText();
  }

  void showPage(Page p) {
    active = p;
    text.setText(p == null ? "" : p.text);
    text.setCaretPosition(0);
    text.setEditable(p != null);
    preview.repaint();
    status.setText(
        p == null
            ? "打开图片、PDF 或 Word 开始工作"
            : "第 "
                + (list.getSelectedIndex() + 1)
                + " / "
                + pages.size()
                + " 页    ·    "
                + p.image.getWidth()
                + " × "
                + p.image.getHeight()
                + "    ·    仅保留在内存中，请及时导出");
  }

  void enable(Component c, boolean value) {
    c.setEnabled(value);
    if (c instanceof Container n) for (Component child : n.getComponents()) enable(child, value);
  }

  void message(String s) {
    JOptionPane.showMessageDialog(frame, s, "青页扫描", JOptionPane.INFORMATION_MESSAGE);
  }

  <T> void job(String label, Callable<T> work, Consumer<T> ok) {
    if (busy) return;
    sync();
    busy = true;
    enable(root, false);
    status.setEnabled(true);
    status.setText(label + "…");
    new SwingWorker<T, Void>() {
      protected T doInBackground() throws Exception {
        return work.call();
      }

      protected void done() {
        busy = false;
        enable(root, true);
        try {
          T v = get();
          showPage(active);
          ok.accept(v);
        } catch (Exception e) {
          Throwable t = e.getCause() == null ? e : e.getCause();
          showPage(active);
          message(t instanceof OutOfMemoryError ? "内存不足，请分批处理" : t.toString());
        }
      }
    }.execute();
  }

  void open() {
    JFileChooser fc = new JFileChooser();
    fc.setMultiSelectionEnabled(true);
    fc.setFileFilter(
        new FileNameExtensionFilter(
            "图片、PDF 或 Word", "png", "jpg", "jpeg", "bmp", "pdf", "doc", "docx"));
    if (fc.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) return;
    File[] in = fc.getSelectedFiles();
    job("正在读取", () -> load(in), this::append);
  }

  void append(List<Page> added) {
    if (added.isEmpty()) return;
    int start = pages.size();
    long size = 0;
    for (List<Page> group : List.of(all(), added))
      for (Page p : group) size += (long) p.original.getWidth() * p.original.getHeight();
    if (size > 92000000 || start + added.size() > 120) {
      message("当前页数或图片总尺寸过大，请分批处理");
      return;
    }
    pages.addAll(added);
    list.setSelectedIndex(start);
    list.ensureIndexIsVisible(start);
  }

  List<Page> all() {
    return Collections.list(pages.elements());
  }

  void export() {
    if (active == null) return;
    String kind = format.getSelectedItem().toString().toLowerCase(Locale.ROOT);
    List<Page> selected = kind.equals("png") || kind.equals("jpg") ? List.of(active) : all();
    JFileChooser fc = new JFileChooser();
    fc.setSelectedFile(new File("青页扫描." + kind));
    fc.setDialogTitle("导出 " + selected.size() + " 页");
    if (fc.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION) return;
    String path = fc.getSelectedFile().getAbsolutePath();
    Path file =
        Path.of(path.toLowerCase(Locale.ROOT).endsWith("." + kind) ? path : path + "." + kind);
    if (Files.exists(file)
        && JOptionPane.showConfirmDialog(frame, "覆盖已有文件？\n" + file, "保存", JOptionPane.YES_NO_OPTION)
            != 0) return;
    job(
        "正在导出",
        () -> {
          Path stage = Files.createTempFile(file.getParent(), ".qingye-", "." + kind);
          try {
            write(selected, stage, kind);
            return Files.move(stage, file, StandardCopyOption.REPLACE_EXISTING);
          } finally {
            Files.deleteIfExists(stage);
          }
        },
        f -> status.setText("已保存到 " + f));
  }

  void edit(int mode) {
    if (active == null) return;
    Page p = active;
    sync();
    if (!p.text.isBlank()
        && JOptionPane.showConfirmDialog(
                frame, "更改图像会清空当前页文字，继续吗？", "处理图片", JOptionPane.YES_NO_OPTION)
            != 0) return;
    job(
        "正在处理",
        () -> {
          if (mode == 0) return p.original;
          if (mode < 0) {
            BufferedImage b = p.image, out = white(b.getHeight(), b.getWidth());
            Graphics2D g = out.createGraphics();
            g.translate(b.getHeight(), 0);
            g.rotate(Math.PI / 2);
            g.drawImage(b, 0, 0, null);
            g.dispose();
            return out;
          }
          return enhance(p.image, mode);
        },
        b -> {
          p.replace(b);
          showPage(p);
        });
  }

  void ocr(boolean whole) {
    if (active == null) return;
    sync();
    List<Page> batch = whole ? all() : List.of(active);
    if (batch.stream().anyMatch(p -> !p.text.isBlank())
        && JOptionPane.showConfirmDialog(
                frame, "重新识别会覆盖选中页面的文字，继续吗？", "文字识别", JOptionPane.YES_NO_OPTION)
            != 0) return;
    job(
        "离线识别中",
        () -> {
          recognize(batch, true);
          return batch.size();
        },
        n -> status.setText("已识别 " + n + " 页，导出前请校对文字"));
  }

  static Reader reader() throws Exception {
    return new Reader(asset("ch_PP-OCRv4_det_infer.onnx"), asset("ch_PP-OCRv4_rec_infer.onnx"));
  }

  static BufferedImage opaque(BufferedImage b) {
    if (!b.getColorModel().hasAlpha()) return b;
    BufferedImage flat = white(b.getWidth(), b.getHeight());
    Graphics2D g = flat.createGraphics();
    g.drawImage(b, 0, 0, null);
    g.dispose();
    return flat;
  }

  void photo() {
    if (busy) return;
    if (active == null) {
      JFileChooser fc = new JFileChooser();
      fc.setFileFilter(new FileNameExtensionFilter("图片", "png", "jpg", "jpeg", "bmp"));
      if (fc.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) return;
      File file = fc.getSelectedFile();
      job(
          "正在打开图片",
          () -> load(new File[] {file}),
          batch -> {
            append(batch);
            if (active != null) photo();
          });
    } else {
      sync();
      new PhotoEditor(this).show();
    }
  }

  void word(boolean manuscript) {
    JFileChooser fc = new JFileChooser();
    fc.setFileFilter(new FileNameExtensionFilter("Word 文档", "doc", "docx"));
    if (fc.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) return;
    File file = fc.getSelectedFile();
    if (manuscript) job("正在提取 Word 正文", () -> WordImport.read(file), this::handDialog);
    else job("正在导入 Word", () -> load(new File[] {file}), this::append);
  }

  void handwriting() {
    sync();
    if (active != null && active.text.isBlank()) {
      job(
          "正在识别当前页",
          () -> {
            recognize(List.of(active), false);
            return active.text;
          },
          this::handDialog);
    } else handDialog(text.getText());
  }

  void handDialog(String initial) {
    JTextArea input = new JTextArea(initial, 12, 38);
    input.setLineWrap(true);
    JComboBox<String> style = new JComboBox<>(styles);
    JComboBox<String> paper = new JComboBox<>(new String[] {"横线纸", "素白纸", "方格纸"});
    JComboBox<String> fontSize = new JComboBox<>(new String[] {"小", "标准", "大", "特大"});
    fontSize.setSelectedIndex(1);
    JPanel options = new JPanel(new GridLayout(1, 3, 6, 0));
    options.add(style);
    options.add(paper);
    options.add(fontSize);
    JPanel source = new JPanel(new FlowLayout(FlowLayout.LEFT));
    button(
        source,
        "从 Word 导入…",
        () -> {
          JFileChooser fc = new JFileChooser();
          fc.setFileFilter(new FileNameExtensionFilter("Word 文档", "docx", "doc"));
          if (fc.showOpenDialog(input) != JFileChooser.APPROVE_OPTION) return;
          File file = fc.getSelectedFile();
          JDialog wait =
              new JDialog(
                  (Window) SwingUtilities.getWindowAncestor(input),
                  "正在读取 Word",
                  Dialog.ModalityType.APPLICATION_MODAL);
          wait.add(new JLabel("    提取正文或识别内嵌图片，请稍候…    "));
          wait.setSize(360, 110);
          wait.setLocationRelativeTo(input);
          wait.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
          new SwingWorker<String, Void>() {
            protected String doInBackground() throws Exception {
              return WordImport.read(file);
            }

            protected void done() {
              wait.dispose();
              try {
                input.setText(get());
                input.setCaretPosition(0);
              } catch (Exception e) {
                JOptionPane.showMessageDialog(input, e.getMessage());
              }
            }
          }.execute();
          wait.setVisible(true);
        });
    if (!pages.isEmpty())
      button(
          source,
          "填入全部已识别正文",
          () -> input.setText(String.join("\n", all().stream().map(p -> p.text).toList())));
    if (JOptionPane.showConfirmDialog(
            frame,
            new Object[] {source, new JScrollPane(input), options, "校对后生成手写稿，新页会追加到工作区。"},
            "转手写",
            JOptionPane.OK_CANCEL_OPTION)
        != 0) return;
    String s = input.getText().strip();
    int i = style.getSelectedIndex(),
        type = paper.getSelectedIndex(),
        sz = fontSize.getSelectedIndex();
    if (!s.isEmpty()) job("生成手写稿", () -> hand(s, i, type, sz), this::append);
  }

  JMenuItem action(JMenu menu, String label, int key, Runnable run) {
    JMenuItem item = new JMenuItem(label);
    if (key != 0)
      item.setAccelerator(
          KeyStroke.getKeyStroke(key, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()));
    item.addActionListener(
        e -> {
          if (!busy) run.run();
        });
    menu.add(item);
    return item;
  }

  JMenuBar menu() {
    JMenuBar bar = new JMenuBar();
    JMenu files = new JMenu("文件"), tools = new JMenu("工具"), about = new JMenu("应用");
    bar.add(files);
    bar.add(tools);
    bar.add(about);
    action(files, "打开图片、PDF 或 Word…", KeyEvent.VK_O, this::open);
    action(files, "导入 Word 正文…", 0, () -> word(false));
    action(files, "导出…", KeyEvent.VK_S, this::export);
    files.addSeparator();
    action(
        files,
        "退出",
        KeyEvent.VK_Q,
        () -> frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING)));
    action(tools, "图片改字…", KeyEvent.VK_E, this::photo);
    action(tools, "Word 转手写…", 0, () -> word(true));
    action(tools, "识别全部", 0, () -> ocr(true));
    action(
        about,
        "关于青页扫描",
        0,
        () ->
            message(
                "青页扫描   "
                    + Installation.VERSION
                    + "\n在本机完成扫描、识别和图片编辑。\nWord 按正文重新排版。退出前请导出，原件请另行保留。"));
    if (WINDOWS) {
      about.addSeparator();
      action(about, "卸载青页扫描…", 0, () -> Installation.ask(this));
    } else if (MAC) action(about, "如何卸载", 0, () -> message("退出后，在访达的“应用程序”中将 Qingye 移到废纸篓。"));
    return bar;
  }

  void dropFiles() {
    root.setTransferHandler(
        new TransferHandler() {
          public boolean canImport(TransferSupport s) {
            return !busy
                && s.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
          }

          public boolean importData(TransferSupport s) {
            if (!canImport(s)) return false;
            try {
              List<?> drops =
                  (List<?>)
                      s.getTransferable()
                          .getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor);
              File[] files = drops.toArray(File[]::new);
              job("正在导入", () -> load(files), Desktop.this::append);
              return true;
            } catch (Exception ex) {
              message(ex.getMessage());
              return false;
            }
          }
        });
    list.setTransferHandler(null);
  }

  JButton button(JPanel panel, String title, Runnable run) {
    JButton b = new JButton(title);
    b.setMargin(new Insets(6, 8, 6, 8));
    b.addActionListener(e -> run.run());
    panel.add(b);
    return b;
  }

  void move(int delta) {
    int i = list.getSelectedIndex(), j = i + delta;
    if (i < 0 || j < 0 || j >= pages.size()) return;
    sync();
    Page a = active;
    pages.set(i, pages.get(j));
    pages.set(j, a);
    list.setSelectedIndex(j);
    list.ensureIndexIsVisible(j);
  }

  void launch() {
    frame.setJMenuBar(menu());
    dropFiles();
    frame.setIconImage(Toolkit.getDefaultToolkit().createImage(asset("logo.png")));
    frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    frame.addWindowListener(
        new WindowAdapter() {
          public void windowClosing(WindowEvent e) {
            if (!busy
                && (pages.isEmpty()
                    || JOptionPane.showConfirmDialog(
                            frame, "退出后不会保留当前工作区，确认已导出？", "青页扫描", JOptionPane.YES_NO_OPTION)
                        == 0)) frame.dispose();
          }
        });
    root.setBorder(new EmptyBorder(10, 14, 12, 14));
    root.setBackground(PAPER);
    actions.setOpaque(false);
    JLabel brand = new JLabel("青页扫描   ");
    brand.setForeground(GREEN);
    brand.setFont(brand.getFont().deriveFont(Font.BOLD, 19f));
    actions.add(brand);
    JButton open = button(actions, "打开文件", this::open);
    open.setBackground(GREEN);
    open.setForeground(Color.WHITE);
    button(actions, "导入 Word", () -> word(false));
    button(actions, "扫描增强", () -> edit(1));
    button(actions, "灰度", () -> edit(2));
    button(actions, "黑白", () -> edit(3));
    button(actions, "旋转", () -> edit(-1));
    button(actions, "还原", () -> edit(0));
    button(actions, "图片改字", this::photo);
    button(actions, "转手写", this::handwriting);
    actions.add(format);
    button(actions, "导出", this::export);
    root.add(actions, BorderLayout.NORTH);
    JPanel left = new JPanel(new BorderLayout(0, 8)), right = new JPanel(new BorderLayout(0, 8));
    left.setOpaque(false);
    right.setOpaque(false);
    left.setPreferredSize(new Dimension(210, 0));
    right.setPreferredSize(new Dimension(280, 0));
    list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    list.setFixedCellHeight(38);
    list.setSelectionBackground(GREEN);
    list.setSelectionForeground(Color.WHITE);
    list.addListSelectionListener(
        e -> {
          if (!e.getValueIsAdjusting() && !busy) {
            sync();
            showPage(list.getSelectedValue());
          }
        });
    left.add(new JLabel("   页面顺序"), BorderLayout.NORTH);
    left.add(new JScrollPane(list));
    JPanel nav = new JPanel(new GridLayout(1, 3, 4, 0));
    button(nav, "上移", () -> move(-1));
    button(nav, "下移", () -> move(1));
    button(
        nav,
        "移除",
        () -> {
          int i = list.getSelectedIndex();
          if (i < 0) return;
          if (JOptionPane.showConfirmDialog(frame, "从工作区移除此页？", "页面管理", JOptionPane.YES_NO_OPTION)
              != 0) return;
          pages.remove(i);
          list.setSelectedIndex(Math.min(i, pages.size() - 1));
          showPage(list.getSelectedValue());
        });
    left.add(nav, BorderLayout.SOUTH);
    text.setLineWrap(true);
    text.setMargin(new Insets(12, 12, 12, 12));
    text.setForeground(INK);
    right.add(new JLabel("   文字校对   ·   修改仅用于文字层"), BorderLayout.NORTH);
    right.add(new JScrollPane(text));
    JPanel read = new JPanel(new GridLayout(1, 2, 6, 0));
    button(read, "识别本页", () -> ocr(false));
    button(read, "识别全部", () -> ocr(true));
    right.add(read, BorderLayout.SOUTH);
    JPanel area = new JPanel(new BorderLayout(12, 0));
    area.setOpaque(false);
    area.add(left, BorderLayout.WEST);
    area.add(right, BorderLayout.EAST);
    area.add(preview);
    root.add(area);
    status.setForeground(GREEN);
    root.add(status, BorderLayout.SOUTH);
    frame.setContentPane(root);
    frame.setMinimumSize(new Dimension(Math.max(970, actions.getPreferredSize().width + 48), 540));
    frame.setSize(1170, 750);
    frame.setLocationRelativeTo(null);
    showPage(null);
    frame.setVisible(true);
  }

  static void check() throws Exception {
    Path tmp = Files.createTempDirectory("qingye-test-");
    try {
      BufferedImage b = white(940, 500);
      Graphics2D g = b.createGraphics();
      g.setColor(Color.BLACK);
      g.setFont(new Font(UI_FONT, Font.PLAIN, 60));
      g.drawString("青页扫描 12345", 90, 140);
      g.dispose();
      Page p = new Page("test", enhance(b, 1));
      List<Page> sample = List.of(p);
      recognize(sample, true);
      if (!p.text.contains("12345")) throw new IOException("OCR: " + p.text);
      for (String f : formats) {
        Path file = tmp.resolve("test." + f);
        write(sample, file, f.toLowerCase(Locale.ROOT));
        if (Files.size(file) < 5) throw new IOException(f);
        if (f.equals("PDF") && load(new File[] {file.toFile()}).size() != 1)
          throw new IOException("PDF");
      }
      for (int i = 0; i < styles.length; i++)
        if (hand("测试", i).size() != 1) throw new IOException("ink");
      try (PageGrid grid = new PageGrid(asset("page-grid.onnx"))) {
        grid.predict(pixels(b), 940, 500);
      }
      System.out.println("OK " + p.text + " / PDF read / 7 exports / 6 fonts / grid");
    } finally {
      try (var files = Files.list(tmp)) {
        for (Path p : files.toList()) Files.deleteIfExists(p);
      }
      Files.deleteIfExists(tmp);
    }
  }

  public static void main(String[] args) throws Exception {
    assets =
        Path.of(Desktop.class.getProtectionDomain().getCodeSource().getLocation().toURI())
            .getParent()
            .resolve("assets");
    if (args.length > 0 && args[0].equals("--check")) {
      check();
      DesktopCheck.run();
      if (args.length > 1) Files.writeString(Path.of(args[1]), "OK", StandardOpenOption.CREATE_NEW);
      return;
    }
    SwingUtilities.invokeLater(
        () -> {
          try {
            com.formdev.flatlaf.FlatLightLaf.setup();
            UIManager.put("Button.arc", 12);
            UIManager.put("Component.arc", 10);
            UIManager.put("TextComponent.arc", 9);
            UIManager.put("Component.focusColor", GREEN);
            UIManager.put(
                "defaultFont", new javax.swing.plaf.FontUIResource(UI_FONT, Font.PLAIN, 14));
          } catch (Exception ignored) {
          }
          for (Object key : new ArrayList<>(UIManager.getDefaults().keySet()))
            if (key.toString().endsWith(".font"))
              UIManager.put(key, new javax.swing.plaf.FontUIResource(UI_FONT, Font.PLAIN, 14));
          new Desktop().launch();
        });
  }
}
