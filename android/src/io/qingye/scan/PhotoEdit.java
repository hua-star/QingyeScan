package io.qingye.scan;

import static io.qingye.scan.Main.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.util.*;

final class PhotoEdit {
  static final int PICK = 16, FONT = 17;

  static final class Target {
    final Rect rect;
    String text;
    boolean dirty;

    Target(Rect rect, String text) {
      this.rect = rect;
      this.text = text;
    }
  }

  static final class Change {
    final int[] old;
    final Rect rect;
    final Target target;
    final String text;
    final boolean dirty, added;

    Change(Target t, LetterPatch patch, boolean newLine) {
      old = patch.pixels;
      rect = patch.area;
      target = t;
      text = t.text;
      dirty = t.dirty;
      added = newLine;
    }
  }

  final Main a;
  final PrintMatch.Fonts fonts;
  final ArrayList<Target> lines = new ArrayList<>();
  final ArrayDeque<Change> undo = new ArrayDeque<>();
  int used, revision, saved;
  Bitmap image;
  LetterBoard board;
  Target selected;
  PrintMatch match;
  TextView status, toggle, undoBtn, caption, show;
  EditText edit;
  Bitmap updated;
  Sample sample;
  boolean newRegion;
  private final Runnable refreshTask = this::preview;

  PhotoEdit(Main main) {
    a = main;
    fonts = new PrintMatch.Fonts(a);
  }

  static void pick(Main a) {
    try {
      a.startActivityForResult(
          new Intent(Intent.ACTION_OPEN_DOCUMENT)
              .addCategory(Intent.CATEGORY_OPENABLE)
              .setType("image/*"),
          PICK);
    } catch (ActivityNotFoundException e) {
      a.toast("未找到系统文件选择器");
    }
  }

  Reader reader() throws Exception {
    a.lib.asset("chars.txt");
    return new Reader(
        a.lib.asset("ch_PP-OCRv4_det_infer.onnx").getPath(),
        a.lib.asset("ch_PP-OCRv4_rec_infer.onnx").getPath());
  }

  void open(Uri uri) {
    a.work(
        "正在定位图片中的文字…",
        () -> {
          File file =
              uri == null
                  ? a.lib.file(a.doc, a.current().view)
                  : File.createTempFile("edit-", ".img", a.getCacheDir());
          try {
            if (uri != null)
              try (InputStream in = a.getContentResolver().openInputStream(uri);
                  OutputStream out = new FileOutputStream(file)) {
                if (in == null) throw new IOException("无法打开图片");
                Exports.transfer(in, out);
              }
            Bitmap src = Library.orient(Library.decode(file, Library.MAX), file);
            if (src.isMutable() && src.getConfig() == Bitmap.Config.ARGB_8888) image = src;
            else {
              image = src.copy(Bitmap.Config.ARGB_8888, true);
              src.recycle();
            }
            if (image == null) throw new IOException("无法读取图片");
          } finally {
            if (uri != null) file.delete();
          }
          int w = image.getWidth(), h = image.getHeight();
          float scale = Math.min(1f, 2450f / Math.max(w, h));
          Bitmap scan =
              scale == 1
                  ? image
                  : Bitmap.createScaledBitmap(
                      image,
                      Math.max(1, Math.round(scale * w)),
                      Math.max(1, Math.round(scale * h)),
                      true);
          try (Reader r = reader()) {
            int[] data = Library.pixels(scan);
            if (scan.hasAlpha())
              for (int i = 0; i < data.length; i++)
                if (Color.alpha(data[i]) < 255)
                  data[i] =
                      LetterPatch.combine(WHITE, data[i] | 0xff000000, Color.alpha(data[i]) / 255f);
            for (Reader.Line line : r.read(data, scan.getWidth(), scan.getHeight())) {
              Rect rect =
                  new Rect(
                      Math.round(w * line.x),
                      Math.round(h * line.y),
                      Math.round(w * (line.x + line.w)),
                      Math.round(h * (line.y + line.h)));
              if (!rect.isEmpty()) lines.add(new Target(rect, line.text));
            }
          } catch (Exception | LinkageError ex) {
            lines.clear();
          } finally {
            if (scan != image) scan.recycle();
          }
        },
        () -> {
          a.photo = this;
          board = new LetterBoard(a, this);
          board.manual = lines.isEmpty();
          screen();
          if (lines.isEmpty()) a.toast("未能自动定位文字，请手动框选");
        });
  }

  static Rect padded(Target target) {
    int pad = Math.max(2, Math.round(target.rect.height() * .12f));
    Rect r = new Rect(target.rect);
    r.inset(-pad, -pad);
    return r;
  }

  void screen() {
    a.start("photo");
    LinearLayout head = a.header("图片改字", a::onBackPressed);
    a.add(head, a.button("保存", true, this::save), WRAP, 40, 0);
    LinearLayout stage = a.add(a.root, a.box(false), MATCH, 0, 1);
    stage.setBackgroundColor(0xffe0e8e4);
    if (board.getParent() != null) ((ViewGroup) board.getParent()).removeView(board);
    a.board = a.add(stage, board, MATCH, 0, 1);
    LinearLayout panel = a.add(a.root, a.box(false), WRAP);
    a.pad(panel, 14, 10);
    panel.setBackgroundColor(WHITE);
    status = a.add(panel, a.label("", 14, INK, true), 44);
    status.setGravity(Gravity.CENTER);
    LinearLayout bar = a.add(panel, a.box(true), 46);
    toggle =
        a.add(
            bar,
            a.button(
                "",
                true,
                () -> {
                  board.manual = !board.manual;
                  state();
                }),
            0,
            MATCH,
            1.45f);
    a.gap(bar, 8);
    undoBtn = a.add(bar, a.button("撤销", false, this::undo), 0, MATCH, 1);
    a.gap(bar, 8);
    show = a.add(bar, a.button("隐藏框", false, () -> {}), 0, MATCH, 1.2f);
    a.click(
        show,
        () -> {
          board.show = !board.show;
          show.setText(board.show ? "隐藏框" : "显示框");
          board.invalidate();
        });
    TextView tip =
        a.add(
            panel,
            a.label(
                image.getWidth() + " × " + image.getHeight() + "   ·   双指放大查看，修改另存为副本",
                12,
                GRAY,
                false),
            38);
    tip.setGravity(Gravity.CENTER);
    state();
  }

  void state() {
    board.show = true;
    show.setText("隐藏框");
    status.setText(board.manual ? "拖动框选一行文字，四周留一点背景" : "点选文字框修改  ·  共 " + lines.size() + " 处");
    toggle.setText(board.manual ? "点选文字" : "手动框选");
    undoBtn.setEnabled(!undo.isEmpty());
    undoBtn.setAlpha(undo.isEmpty() ? .4f : 1);
    board.invalidate();
  }

  void select(Target line, boolean manual) {
    selected = line;
    newRegion = manual;
    a.work(
        "正在匹配字形和颜色…",
        () -> {
          LetterPatch patch =
              new LetterPatch(
                  image, manual || line.dirty && line.text.isEmpty() ? line.rect : padded(line));
          if (manual) {
            try (Reader r = reader()) {
              String guess =
                  r.readLine(
                      patch.pixels, patch.w, patch.h, new Reader.Box(0, 0, patch.w, patch.h));
              if (guess.length() < 160) line.text = guess;
            } catch (Exception | LinkageError ignored) {
              line.text = "";
            }
          }
          match = new PrintMatch(fonts, patch, line.text);
        },
        this::compose);
  }

  final class Sample extends View {
    boolean prior;
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    Sample() {
      super(a);
      setContentDescription("改字效果预览，按住查看原图");
    }

    @Override
    protected void onDraw(Canvas c) {
      if (match == null) return;
      Rect zone = match.patch.area;
      int extra = Math.max(4, zone.height() / 2);
      Rect context = new Rect(zone);
      context.inset(-extra, -extra);
      context.intersect(0, 0, image.getWidth(), image.getHeight());
      float s =
          Math.min(
              (getWidth() - a.dp(24f)) / (float) context.width(),
              (getHeight() - a.dp(20f)) / (float) context.height());
      if (s <= 0) return;
      c.save();
      c.translate(
          getWidth() / 2f - s * context.exactCenterX(),
          getHeight() / 2f - s * context.exactCenterY());
      c.scale(s, s);
      c.clipRect(context);
      c.drawColor(Color.WHITE);
      c.drawBitmap(image, context, context, paint);
      if (!prior && updated != null) {
        c.save();
        c.clipRect(zone);
        c.drawColor(Color.WHITE);
        c.drawBitmap(updated, null, zone, paint);
        c.restore();
      }
      c.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
      prior =
          e.getActionMasked() != MotionEvent.ACTION_UP
              && e.getActionMasked() != MotionEvent.ACTION_CANCEL;
      invalidate();
      return true;
    }
  }

  TextView action(LinearLayout line, String title, Runnable fn) {
    TextView t = a.add(line, a.label(title, 14, GREEN, true), 0, MATCH, 1);
    t.setGravity(Gravity.CENTER);
    a.one(t);
    a.round(t, MINT, 12);
    a.click(t, fn);
    return t;
  }

  void compose() {
    a.start("replace");
    updated = null;
    LinearLayout head = a.header("修改文字", a::onBackPressed);
    a.add(head, a.button("应用", true, this::apply), WRAP, 40, 0);
    LinearLayout stage = a.add(a.root, a.box(false), MATCH, 0, 1);
    stage.setBackgroundColor(0xffe1eae6);
    sample = a.add(stage, new Sample(), MATCH, 0, 1);
    TextView tip = a.add(stage, a.label("按住预览区对比原图", 12, GRAY, false), 32);
    tip.setGravity(Gravity.CENTER);
    LinearLayout box = a.add(a.root, a.box(false), WRAP);
    box.setBackgroundColor(WHITE);
    a.pad(box, 16, 12);
    LinearLayout line = a.add(box, a.box(true), 40);
    TextView orig =
        a.add(
            line,
            a.label(
                match.original.isEmpty() ? "未识别文字，将替换整个选区" : "原文  " + match.original,
                14,
                GRAY,
                false),
            0,
            MATCH,
            1);
    a.one(orig);
    a.add(line, a.button("校正原文", false, this::correct), WRAP, MATCH, 0);
    a.gap(box, 8);
    edit = a.add(box, new EditText(a), 52);
    edit.setSingleLine();
    edit.setTextSize(18);
    edit.setTextColor(INK);
    edit.setHint("输入要显示的文字，留空可擦除");
    edit.setFilters(
        new InputFilter[] {
          new InputFilter.LengthFilter(Math.max(200, match.original.length() + 32))
        });
    a.round(edit, PAPER, 12);
    a.pad(edit, 12, 2);
    edit.setText(match.original);
    edit.setSelection(edit.length());
    edit.addTextChangedListener(
        new TextWatcher() {
          public void afterTextChanged(Editable s) {
            queue();
          }

          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}
        });
    caption = a.add(box, a.label("", 13, GRAY, false), 40);
    a.one(caption);
    LinearLayout row = a.add(box, a.box(true), 44);
    action(row, "字体", this::chooseFace);
    a.gap(row, 6);
    action(row, "字色", this::chooseColor);
    a.gap(row, 6);
    action(row, "微调", this::adjust);
    a.gap(row, 6);
    action(
        row,
        "重置",
        () -> {
          match = new PrintMatch(fonts, match.patch, match.original);
          preview();
        });
    preview();
  }

  void queue() {
    if (sample != null) {
      sample.removeCallbacks(refreshTask);
      sample.postDelayed(refreshTask, 90);
    }
  }

  String value() {
    return edit.getText().toString();
  }

  void preview() {
    if (match == null || sample == null) return;
    sample.removeCallbacks(refreshTask);
    try {
      updated = match.render(value());
      sample.invalidate();
      String info = (match.family < 0 ? "自动匹配 · " : "") + PrintMatch.NAMES[match.face()];
      if (match.reused > 0) info += "   ·   复用 " + match.reused + " 个原字";
      else if (value().equals(match.original)) info += "   ·   在上方改动目标文字";
      else if (value().trim().isEmpty()) info = "将擦除选中的文字";
      else if (value().length() != match.original.length()) info += "   ·   字数变化，请检查间距";
      else info += "   ·   可微调粗细和位置";
      caption.setText(info);
    } catch (Exception | OutOfMemoryError e) {
      updated = null;
      caption.setText("预览失败，请缩短文字或重新框选");
      sample.invalidate();
    }
  }

  void correct() {
    EditText e = new EditText(a);
    e.setSingleLine();
    e.setText(match.original);
    e.setHint("没识别出来时，可留空整行替换");
    e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(200)});
    LinearLayout box = a.box(false);
    a.pad(box, 16, 4);
    a.add(box, e, 60);
    new AlertDialog.Builder(a)
        .setTitle("原图上写的文字")
        .setMessage("按原图填写，便于准确定位改动的字。输入框会同步为校正后的原文。")
        .setView(box)
        .setNegativeButton("取消", null)
        .setPositiveButton(
            "确定",
            (d, i) -> {
              String s = e.getText().toString();
              match = new PrintMatch(fonts, match.patch, s);
              edit.setText(s);
              edit.setSelection(s.length());
              preview();
            })
        .show();
  }

  void chooseFace() {
    ArrayList<String> list = new ArrayList<>();
    list.add("自动匹配 · " + PrintMatch.NAMES[match.auto] + "，优先复用原字");
    for (int i = 0; i < 9; i++) list.add(PrintMatch.NAMES[i]);
    if (fonts.faces[9] != null) list.add("已导入的字体");
    list.add("选择本机字体文件（TTF / OTF）");
    a.choose(
        "字体",
        list.toArray(new String[0]),
        i -> {
          if (i == list.size() - 1) {
            try {
              a.startActivityForResult(
                  new Intent(Intent.ACTION_OPEN_DOCUMENT)
                      .addCategory(Intent.CATEGORY_OPENABLE)
                      .setType("*/*"),
                  FONT);
            } catch (ActivityNotFoundException e) {
              a.toast("未找到系统文件选择器");
            }
          } else {
            match.family = i - 1;
            preview();
          }
        });
  }

  void loadFont(Uri uri) {
    a.work(
        "正在读取字体",
        () -> {
          File file = File.createTempFile("print-", ".ttf", a.getCacheDir());
          try {
            try (InputStream in = a.getContentResolver().openInputStream(uri);
                OutputStream out = new FileOutputStream(file)) {
              if (in == null) throw new IOException("文件不可读");
              byte[] buffer = new byte[32768];
              int n, total = 0;
              while ((n = in.read(buffer)) != -1) {
                total += n;
                if (total > 64 * 1024 * 1024) throw new IOException("请选择 64 MB 以内的字体");
                out.write(buffer, 0, n);
              }
            }
            fonts.custom(file);
          } finally {
            file.delete();
          }
        },
        () -> {
          match.family = 9;
          preview();
        });
  }

  void chooseColor() {
    a.choose(
        "字色",
        new String[] {
          "自动取色  " + String.format("#%06X", match.patch.foreground & 0xffffff),
          "黑色",
          "深灰",
          "白色",
          "红色",
          "深蓝",
          "自定义颜色"
        },
        i -> {
          if (i == 6) {
            a.input(
                "十六进制颜色",
                String.format("#%06X", match.color & 0xffffff),
                s -> {
                  try {
                    match.color = Color.parseColor(s.startsWith("#") ? s : "#" + s);
                    preview();
                  } catch (IllegalArgumentException e) {
                    a.toast("请输入如 #315971 的颜色");
                  }
                });
            return;
          }
          match.color =
              new int[] {
                    match.patch.foreground,
                    Color.BLACK,
                    0xff444444,
                    Color.WHITE,
                    0xffcb2524,
                    0xff134587
                  }
                  [i];
          preview();
        });
  }

  void adjust() {
    String[] keys = {"字号", "字宽", "粗细", "左右位置", "上下位置", "倾斜角度", "整词间距"};
    int[] values = {
      match.scale, match.width, match.weight, match.shiftX, match.shiftY, match.angle, match.spacing
    };
    int offset = Math.max(5, Math.min(150, match.patch.ink.height() / 2));
    int[] lo = {55, 55, -8, -offset, -offset, -25, -10},
        hi = {150, 150, 15, offset, offset, 25, 10};
    a.choose(
        "微调笔画与排版",
        keys,
        index -> {
          LinearLayout panel = a.box(false);
          a.pad(panel, 18, 12);
          TextView val = a.add(panel, a.label("", 15, INK, true), 34);
          SeekBar bar = a.add(panel, new SeekBar(a), 50);
          bar.setMax(hi[index] - lo[index]);
          bar.setProgress(values[index] - lo[index]);
          String unit = index < 2 ? "%" : index == 5 ? "°" : index == 2 ? "" : " px";
          val.setText(keys[index] + "    " + values[index] + unit);
          bar.setOnSeekBarChangeListener(
              new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar b) {}

                public void onStopTrackingTouch(SeekBar b) {
                  preview();
                }

                public void onProgressChanged(SeekBar b, int p, boolean user) {
                  int value = p + lo[index];
                  val.setText(keys[index] + "    " + value + unit);
                  change(index, value);
                  queue();
                }
              });
          AlertDialog d =
              new AlertDialog.Builder(a)
                  .setView(panel)
                  .setPositiveButton("完成", null)
                  .setNegativeButton(
                      "取消",
                      (v, k) -> {
                        change(index, values[index]);
                        preview();
                      })
                  .create();
          d.setOnCancelListener(
              v -> {
                change(index, values[index]);
                preview();
              });
          d.show();
          if (d.getWindow() != null) d.getWindow().setGravity(Gravity.BOTTOM);
        });
  }

  void change(int i, int n) {
    switch (i) {
      case 0:
        match.scale = n;
        break;
      case 1:
        match.width = n;
        break;
      case 2:
        match.weight = n;
        break;
      case 3:
        match.shiftX = n;
        break;
      case 4:
        match.shiftY = n;
        break;
      case 5:
        match.angle = n;
        break;
      case 6:
        match.spacing = n;
        break;
    }
  }

  void apply() {
    if (value().equals(match.original) && !match.original.isEmpty()) {
      a.toast("请先改动要替换的文字");
      return;
    }
    if (value().trim().isEmpty()) a.confirm("擦除选中的文字？可以在保存前撤销。", this::commit);
    else commit();
  }

  void commit() {
    preview();
    if (updated == null) return;
    LetterPatch patch = match.patch;
    Change change = new Change(selected, patch, newRegion);
    Rect r = patch.area;
    image.setPixels(Library.pixels(updated), 0, patch.w, r.left, r.top, patch.w, patch.h);
    if (newRegion) lines.add(selected);
    selected.text = value();
    selected.dirty = true;
    if (saved > revision) saved = -1;
    undo.push(change);
    used += change.old.length;
    revision++;
    while (undo.size() > 1 && (used > 3100000 || undo.size() > 30))
      used -= undo.removeLast().old.length;
    board.manual = false;
    closeEditor();
  }

  void undo() {
    if (undo.isEmpty()) return;
    Change change = undo.pop();
    used -= change.old.length;
    revision--;
    Rect r = change.rect;
    image.setPixels(change.old, 0, r.width(), r.left, r.top, r.width(), r.height());
    if (change.added) lines.remove(change.target);
    change.target.text = change.text;
    change.target.dirty = change.dirty;
    state();
  }

  void closeEditor() {
    sample.removeCallbacks(refreshTask);
    ((InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(edit.getWindowToken(), 0);
    updated = null;
    match = null;
    edit = null;
    sample = null;
    selected = null;
    screen();
  }

  void back() {
    if (match != null) {
      if (value().equals(match.original)) closeEditor();
      else a.confirm("放弃这一次文字修改？", this::closeEditor);
    } else if (revision == saved) a.detail();
    else a.confirm("退出图片改字？尚未保存的修改会丢失。", a::detail);
  }

  void save() {
    a.choose(
        "保存改好的图片",
        new String[] {"无损 PNG · 保存到文件", "保存到青页扫描 · 新建单页副本"},
        i -> {
          if (i == 0) png();
          else libraryCopy();
        });
  }

  void png() {
    String title = "改字 " + Library.date(System.currentTimeMillis(), "yyyyMMdd-HHmmss") + ".png";
    File out = new File(Files.dir(a), Library.uid() + ".png");
    a.work(
        "正在保存无损图片…",
        () -> {
          try (OutputStream stream = new BufferedOutputStream(new FileOutputStream(out))) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream))
              throw new IOException("PNG 编码失败");
          } catch (Exception ex) {
            out.delete();
            throw ex;
          }
        },
        () -> {
          a.exportName = out.getName();
          try {
            a.startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_TITLE, title),
                13);
          } catch (ActivityNotFoundException ex) {
            out.delete();
            a.exportName = "";
            a.toast("未找到系统文件选择器");
          }
        });
  }

  void libraryCopy() {
    Library.Doc doc = new Library.Doc();
    doc.title = "图片改字 " + Library.date(System.currentTimeMillis(), "MM月dd日 HH:mm");
    if (a.doc != null) doc.folder = a.doc.folder;
    a.work(
        "正在保存副本…",
        () -> {
          Bitmap flat = image;
          try {
            if (image.hasAlpha()) {
              flat =
                  Bitmap.createBitmap(image.getWidth(), image.getHeight(), Bitmap.Config.ARGB_8888);
              flat.eraseColor(WHITE);
              new Canvas(flat).drawBitmap(image, 0, 0, null);
            }
            doc.pages.add(new Library.Page(a.lib.store(doc, flat)));
            a.lib.save(doc);
          } catch (Exception | OutOfMemoryError ex) {
            a.lib.delete(doc);
            throw ex;
          } finally {
            if (flat != image) flat.recycle();
          }
        },
        () -> {
          a.doc = doc;
          a.index = 0;
          a.detail();
          a.toast("已保存为独立副本");
        });
  }
}
