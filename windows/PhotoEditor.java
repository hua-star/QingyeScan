package io.qingye.scan;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import javax.swing.filechooser.FileNameExtensionFilter;

// Edits are made on a private working copy and committed only on explicit completion.
final class PhotoEditor {
  record Target(Rectangle rect, String text) {}

  record Change(LetterPatch patch, List<Target> targets) {}

  static class Session {
    final BufferedImage image;
    List<Target> targets = List.of();
    final ArrayDeque<Change> undo = new ArrayDeque<>();
    int count, history;

    Session(BufferedImage original) {
      int w = original.getWidth(), h = original.getHeight();
      image =
          new BufferedImage(
              w,
              h,
              original.getColorModel().hasAlpha()
                  ? BufferedImage.TYPE_INT_ARGB
                  : BufferedImage.TYPE_INT_RGB);
      image.setRGB(0, 0, w, h, Desktop.pixels(original), 0, w);
    }

    void apply(LetterPatch patch, BufferedImage result, String value) {
      Rectangle r = patch.area;
      undo.addLast(new Change(patch, targets));
      history += patch.pixels.length;
      count++;
      while (undo.size() > 30 || history > 3100000)
        history -= undo.removeFirst().patch.pixels.length;
      image.setRGB(r.x, r.y, r.width, r.height, Desktop.pixels(result), 0, r.width);
      List<Target> keep = new ArrayList<>();
      for (Target t : targets) if (!t.rect.intersects(r)) keep.add(t);
      if (!value.isBlank()) keep.add(new Target(new Rectangle(r), value));
      targets = keep;
    }

    void undo() {
      if (undo.isEmpty()) return;
      Change c = undo.removeLast();
      LetterPatch p = c.patch;
      history -= p.pixels.length;
      count--;
      image.setRGB(p.area.x, p.area.y, p.w, p.h, p.pixels, 0, p.w);
      targets = c.targets;
    }
  }

  static Rectangle padded(Target t) {
    Rectangle rect = new Rectangle(t.rect);
    int pad = Math.max(2, Math.round(rect.height * .12f));
    rect.grow(pad, pad);
    return rect;
  }

  static List<Target> detect(BufferedImage b, Reader r) throws Exception {
    int w = b.getWidth(), h = b.getHeight();
    double scale = Math.min(1, 2450. / Math.max(w, h));
    int sw = Math.max(1, (int) Math.round(w * scale)),
        sh = Math.max(1, (int) Math.round(h * scale));
    BufferedImage scan = Desktop.white(sw, sh);
    Graphics2D g = scan.createGraphics();
    PrintMatch.hints(g);
    g.drawImage(b, 0, 0, sw, sh, null);
    g.dispose();
    List<Target> out = new ArrayList<>();
    for (Reader.Line line : r.read(Desktop.pixels(scan), sw, sh)) {
      int x = Math.round(w * line.x), y = Math.round(h * line.y);
      Rectangle box =
          new Rectangle(
              x, y, Math.round(w * (line.x + line.w)) - x, Math.round(h * (line.y + line.h)) - y);
      if (!box.isEmpty()) out.add(new Target(box, line.text));
    }
    return out;
  }

  final JDialog dialog;
  final Session session;
  final Desktop app;
  final Board board = new Board();
  final JScrollPane scroll = new JScrollPane(board);
  final JPanel form = new JPanel();
  final JTextField before = new JTextField(), after = new JTextField();
  final JLabel info = new JLabel(), hint = new JLabel("点击绿色框，或用鼠标拖出单行选区");
  final JLabel zoom = new JLabel("100%");
  final JButton color = new JButton("字色"),
      apply = new JButton("应用此处"),
      finish = new JButton("完成编辑"),
      undo = new JButton("撤销"),
      retry = new JButton("重新识别");
  final JComboBox<String> family = new JComboBox<>();
  final JCheckBox reuse = new JCheckBox("优先复用原图中的同字", true);
  final PrintMatch.Fonts fonts = new PrintMatch.Fonts();
  final JSpinner size = num(100, 40, 180),
      width = num(100, 40, 180),
      weight = num(0, -8, 16),
      spacing = num(0, -50, 50),
      dx = num(0, -200, 200),
      dy = num(0, -200, 200),
      angle = num(0, -45, 45);
  final javax.swing.Timer timer = new javax.swing.Timer(155, e -> render());
  LetterPatch patch;
  PrintMatch match;
  BufferedImage preview;
  boolean busy, compare, updating;
  int chosen;
  double factor = 1;

  static JSpinner num(int n, int a, int b) {
    return new JSpinner(new SpinnerNumberModel(n, a, b, 1));
  }

  static int val(JSpinner s) {
    return (int) s.getValue();
  }

  PhotoEditor(Desktop parent) {
    app = parent;
    session = new Session(app.active.image);
    dialog = new JDialog(app.frame, "图片改字    /    " + app.active.name, true);
    dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
    dialog.addWindowListener(
        new WindowAdapter() {
          public void windowClosing(WindowEvent e) {
            cancel();
          }
        });
    timer.setRepeats(false);
    JPanel content = new JPanel(new BorderLayout(12, 10));
    content.setBackground(Desktop.PAPER);
    content.setBorder(new EmptyBorder(14, 14, 14, 14));
    JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
    tools.setOpaque(false);
    tools.add(retry);
    retry.addActionListener(
        e -> {
          if (!busy && leave()) detectAll();
        });
    tools.add(undo);
    undo.addActionListener(
        e -> {
          if (!busy && leave()) {
            session.undo();
            clear();
          }
        });
    app.button(tools, "适应窗口", this::fit);
    app.button(tools, "−", () -> scale(factor / 1.3));
    tools.add(zoom);
    app.button(tools, "＋", () -> scale(factor * 1.3));
    JButton compareButton = new JButton("按住看原图");
    compareButton
        .getModel()
        .addChangeListener(
            e -> {
              compare = compareButton.getModel().isPressed();
              board.repaint();
            });
    tools.add(compareButton);
    tools.add(hint);
    content.add(tools, BorderLayout.NORTH);
    scroll.getViewport().setBackground(new Color(0xe2ebe7));
    scroll.getVerticalScrollBar().setUnitIncrement(36);
    scroll.setWheelScrollingEnabled(false);
    scroll.addMouseWheelListener(
        e -> {
          if (e.isControlDown() || e.isMetaDown())
            scale(factor * Math.pow(1.15, -e.getPreciseWheelRotation()));
          else {
            JScrollBar bar =
                e.isShiftDown() ? scroll.getHorizontalScrollBar() : scroll.getVerticalScrollBar();
            bar.setValue(bar.getValue() + e.getWheelRotation() * 48);
          }
        });
    content.add(scroll);
    form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
    form.setBorder(new EmptyBorder(5, 5, 5, 5));
    form.setOpaque(false);
    row(new JLabel("原文    ·    识别有误可直接校正"));
    row(before);
    row(new JLabel("替换为    ·    清空可擦除"));
    row(after);
    family.addItem("自动匹配");
    for (int i = 0; i < 9; i++) family.addItem(PrintMatch.NAMES[i]);
    row(family);
    row(reuse);
    JButton custom = new JButton("导入字体…");
    custom.addActionListener(e -> custom());
    row(color, custom);
    color.addActionListener(
        e -> {
          Color v = JColorChooser.showDialog(dialog, "选择字色", new Color(chosen));
          if (v != null) {
            chosen = v.getRGB();
            render();
          }
        });
    pair("字号 %", size, "字宽 %", width);
    pair("粗细", weight, "字距", spacing);
    pair("水平", dx, "垂直", dy);
    pair("角度 °", angle, "", new JLabel());
    info.setForeground(Desktop.GREEN);
    row(info);
    JButton reset = new JButton("取消选区");
    reset.addActionListener(e -> clear());
    row(reset, apply);
    apply.putClientProperty("JButton.buttonType", "default");
    apply.addActionListener(e -> applySelection());
    JPanel side = new JPanel(new BorderLayout());
    side.setPreferredSize(new Dimension(311, 1));
    side.setOpaque(false);
    JScrollPane controls = new JScrollPane(form);
    controls.setBorder(null);
    controls.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    controls.getVerticalScrollBar().setUnitIncrement(22);
    controls.getViewport().setBackground(Desktop.PAPER);
    side.add(controls);
    JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 0));
    buttons.setOpaque(false);
    buttons.setBorder(new EmptyBorder(10, 4, 2, 4));
    app.button(buttons, "返回", this::cancel);
    buttons.add(finish);
    finish.setBackground(Desktop.GREEN);
    finish.setForeground(Color.WHITE);
    finish.addActionListener(e -> finish());
    side.add(buttons, BorderLayout.SOUTH);
    content.add(side, BorderLayout.EAST);
    DocumentListener changes =
        new DocumentListener() {
          public void insertUpdate(DocumentEvent e) {
            schedule();
          }

          public void removeUpdate(DocumentEvent e) {
            schedule();
          }

          public void changedUpdate(DocumentEvent e) {
            schedule();
          }
        };
    before.getDocument().addDocumentListener(changes);
    after.getDocument().addDocumentListener(changes);
    family.addActionListener(e -> schedule());
    reuse.addActionListener(e -> schedule());
    for (JSpinner n : new JSpinner[] {size, width, weight, spacing, dx, dy, angle})
      n.addChangeListener(e -> schedule());
    dialog.setContentPane(content);
    dialog.setMinimumSize(new Dimension(940, 560));
    dialog.setSize(app.frame.getSize());
    dialog.setLocationRelativeTo(app.frame);
    clear();
  }

  void row(JComponent... items) {
    JPanel p = new JPanel(new GridLayout(1, items.length, 6, 0));
    p.setOpaque(false);
    for (JComponent c : items) p.add(c);
    p.setPreferredSize(new Dimension(260, 31));
    p.setMaximumSize(new Dimension(2000, 31));
    form.add(p);
    form.add(Box.createVerticalStrut(6));
  }

  void pair(String l, JComponent a, String r, JComponent b) {
    JPanel[] p = {new JPanel(new BorderLayout(4, 0)), new JPanel(new BorderLayout(4, 0))};
    for (JPanel v : p) v.setOpaque(false);
    p[0].add(new JLabel(l), BorderLayout.WEST);
    p[0].add(a);
    p[1].add(new JLabel(r), BorderLayout.WEST);
    p[1].add(b);
    row(p);
  }

  void show() {
    SwingUtilities.invokeLater(
        () -> {
          fit();
          detectAll();
        });
    dialog.setVisible(true);
  }

  void fit() {
    Dimension d = scroll.getViewport().getExtentSize();
    scale(
        Math.min(
            (d.width - 36.) / session.image.getWidth(),
            (d.height - 36.) / session.image.getHeight()));
  }

  void scale(double n) {
    JViewport port = scroll.getViewport();
    Point pt = port.getViewPosition();
    Dimension d = port.getExtentSize();
    double cx = (pt.x + d.width * .5 - board.x0()) / factor,
        cy = (pt.y + d.height * .5 - board.y0()) / factor;
    factor = Math.max(.05, Math.min(10, n));
    zoom.setText(Math.round(factor * 100) + "%");
    board.revalidate();
    board.repaint();
    SwingUtilities.invokeLater(
        () ->
            board.scrollRectToVisible(
                new Rectangle(
                    (int) (cx * factor + board.x0() - d.width * .5),
                    (int) (cy * factor + board.y0() - d.height * .5),
                    d.width,
                    d.height)));
  }

  void schedule() {
    if (!updating && patch != null) {
      apply.setEnabled(false);
      timer.restart();
    }
  }

  void custom() {
    JFileChooser fc = new JFileChooser();
    fc.setFileFilter(new FileNameExtensionFilter("字体", "ttf", "otf"));
    if (fc.showOpenDialog(dialog) != JFileChooser.APPROVE_OPTION) return;
    try {
      fonts.custom(fc.getSelectedFile());
      if (family.getItemCount() == 10) family.addItem("导入字体");
      family.setSelectedIndex(10);
      render();
    } catch (Exception ex) {
      JOptionPane.showMessageDialog(dialog, "无法读取该字体，请选用有效的 TTF 或 OTF");
    }
  }

  void clear() {
    updating = true;
    timer.stop();
    before.setText("");
    after.setText("");
    info.setText("拖框或点选一行文字");
    patch = null;
    match = null;
    preview = null;
    app.enable(form, false);
    updating = false;
    undo.setEnabled(!session.undo.isEmpty());
    finish.setEnabled(session.count > 0);
    board.repaint();
  }

  void select(Target t, boolean manual) {
    if (busy || !leave()) return;
    clear();
    try {
      patch = new LetterPatch(session.image, manual ? t.rect : padded(t));
      if (!manual) {
        populate(t.text);
        return;
      }
      work(
          "读取选区…",
          () -> {
            try (Reader r = Desktop.reader()) {
              return r.readLine(
                  patch.pixels, patch.w, patch.h, new Reader.Box(0, 0, patch.w, patch.h));
            } catch (Exception | LinkageError ex) {
              return "";
            }
          },
          s -> populate(s.length() <= 160 ? s : ""));
    } catch (IOException e) {
      hint.setText(e.getMessage());
    }
  }

  void populate(String value) {
    updating = true;
    app.enable(form, true);
    before.setText(value);
    after.setText(value);
    family.setSelectedIndex(0);
    reuse.setSelected(true);
    chosen = patch.foreground;
    for (JSpinner n : new JSpinner[] {weight, spacing, dx, dy, angle}) n.setValue(0);
    size.setValue(100);
    width.setValue(100);
    updating = false;
    render();
    hint.setText("修改右侧文字后可在图中预览");
    after.requestFocusInWindow();
    after.selectAll();
  }

  void render() {
    timer.stop();
    if (patch == null) return;
    String old = before.getText(), next = after.getText();
    if (old.codePointCount(0, old.length()) > 160 || next.codePointCount(0, next.length()) > 160) {
      preview = null;
      apply.setEnabled(false);
      info.setText("单次最多 160 字");
      board.repaint();
      return;
    }
    if (match == null || !old.equals(match.original)) match = new PrintMatch(fonts, patch, old);
    match.scale = val(size);
    match.width = val(width);
    match.weight = val(weight);
    match.spacing = val(spacing);
    match.shiftX = val(dx);
    match.shiftY = val(dy);
    match.angle = val(angle);
    match.color = chosen;
    match.copy = reuse.isSelected();
    match.family = family.getSelectedIndex() - 1;
    color.setText(String.format("字色 #%06X", chosen & 0xffffff));
    preview = match.render(next);
    info.setText("匹配 " + PrintMatch.NAMES[match.face()] + "   ·   复用 " + match.reused + " 字");
    boolean changed = !Arrays.equals(patch.pixels, Desktop.pixels(preview));
    apply.setEnabled(changed);
    finish.setEnabled(changed || session.count > 0);
    board.repaint();
  }

  boolean applySelection() {
    if (patch == null) return true;
    render();
    if (preview == null) return false;
    if (apply.isEnabled()) session.apply(patch, preview, after.getText());
    clear();
    hint.setText("已应用 " + session.count + " 处，可继续选字或完成编辑");
    return true;
  }

  boolean leave() {
    if (patch == null) return true;
    render();
    if (preview != null && !apply.isEnabled()) return true;
    int choice =
        JOptionPane.showConfirmDialog(
            dialog, "应用当前选区的修改？", "图片改字", JOptionPane.YES_NO_CANCEL_OPTION);
    return choice == 1 || (choice == 0 && applySelection());
  }

  void cancel() {
    if (busy) return;
    if ((session.count > 0 || patch != null && !after.getText().equals(before.getText()))
        && JOptionPane.showConfirmDialog(dialog, "放弃未保存的图片修改？", "图片改字", JOptionPane.YES_NO_OPTION)
            != 0) return;
    timer.stop();
    dialog.dispose();
  }

  void finish() {
    if (busy || !applySelection() || session.count == 0) return;
    if (!app.active.text.isBlank()
        && JOptionPane.showConfirmDialog(
                dialog, "改图会清空这页的旧识别文字。完成后可重新识别，继续吗？", "更新图片", JOptionPane.YES_NO_OPTION)
            != 0) return;
    app.active.replace(session.image);
    app.showPage(app.active);
    app.format.setSelectedItem("PNG");
    app.status.setText("改字已应用到当前页，点“导出”另存 PNG。原文件未改动。");
    dialog.dispose();
  }

  <T> void work(String label, Callable<T> task, Consumer<T> done) {
    busy = true;
    retry.setEnabled(false);
    finish.setEnabled(false);
    undo.setEnabled(false);
    hint.setText(label);
    board.repaint();
    new SwingWorker<T, Void>() {
      protected T doInBackground() throws Exception {
        return task.call();
      }

      protected void done() {
        busy = false;
        retry.setEnabled(true);
        finish.setEnabled(session.count > 0);
        undo.setEnabled(!session.undo.isEmpty());
        try {
          done.accept(get());
        } catch (Exception e) {
          clear();
          hint.setText("识别失败，可手动框选");
        }
        board.repaint();
      }
    }.execute();
  }

  void detectAll() {
    clear();
    work(
        "识别图片文字中…",
        () -> {
          try (Reader r = Desktop.reader()) {
            return detect(session.image, r);
          }
        },
        v -> {
          session.targets = v;
          hint.setText("识别到 " + v.size() + " 行，点击绿色框或拖选一行");
        });
  }

  final class Board extends JPanel {
    Point start;
    Rectangle drag;

    Board() {
      setBackground(new Color(0xe2ebe7));
      setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
      MouseAdapter mouse =
          new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
              if (busy || !SwingUtilities.isLeftMouseButton(e)) return;
              start = point(e);
              drag = null;
            }

            public void mouseDragged(MouseEvent e) {
              if (start == null) return;
              drag = new Rectangle(start);
              drag.add(point(e));
              repaint();
            }

            public void mouseReleased(MouseEvent e) {
              if (start == null) return;
              Point p = start;
              start = null;
              Rectangle rect = drag;
              drag = null;
              repaint();
              if (rect != null && rect.width >= 4 && rect.height >= 4) {
                select(new Target(rect, ""), true);
                return;
              }
              for (Target t : session.targets)
                if (t.rect.contains(p)) {
                  select(t, false);
                  return;
                }
            }
          };
      addMouseListener(mouse);
      addMouseMotionListener(mouse);
    }

    int x0() {
      return (int) Math.round((getWidth() - factor * session.image.getWidth()) * .5);
    }

    int y0() {
      return (int) Math.round((getHeight() - factor * session.image.getHeight()) * .5);
    }

    Point point(MouseEvent e) {
      return new Point(
          (int) Math.round((e.getX() - x0()) / factor),
          (int) Math.round((e.getY() - y0()) / factor));
    }

    public Dimension getPreferredSize() {
      return new Dimension(
          (int) (factor * session.image.getWidth()) + 28,
          (int) (factor * session.image.getHeight()) + 28);
    }

    protected void paintComponent(Graphics raw) {
      super.paintComponent(raw);
      Graphics2D g = (Graphics2D) raw.create();
      PrintMatch.hints(g);
      g.translate(x0(), y0());
      g.scale(factor, factor);
      g.drawImage(compare ? app.active.image : session.image, 0, 0, Color.WHITE, null);
      if (!compare) {
        g.setStroke(new BasicStroke((float) (1.35 / factor)));
        if (patch == null) {
          g.setColor(new Color(0, 136, 99, 196));
          for (Target t : session.targets) g.draw(t.rect);
        } else {
          if (preview != null) g.drawImage(preview, patch.area.x, patch.area.y, Color.WHITE, null);
          g.setColor(new Color(0x05705a));
          g.draw(patch.area);
        }
        if (drag != null) {
          g.setColor(new Color(20, 170, 135, 50));
          g.fill(drag);
          g.setColor(Desktop.GREEN);
          g.draw(drag);
        }
      }
      g.dispose();
    }
  }
}
