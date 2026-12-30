package io.qingye.scan;

import static io.qingye.scan.Library.*;

import android.app.*;
import android.content.*;
import android.content.ClipboardManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.print.*;
import android.provider.MediaStore;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Main extends Activity {
  static final int INK = 0xff152d29,
      GREEN = 0xff086b57,
      MINT = 0xffe0f1e9,
      PAPER = 0xfff5f7f5,
      GRAY = 0xff5e736d,
      WHITE = 0xffffffff;
  static final int MATCH = -1, WRAP = -2;
  final ExecutorService jobs = Executors.newSingleThreadExecutor();
  TextView status;
  Library lib;
  ArrayList<Doc> docs;
  Doc doc;
  int index, sort;
  String query = "", folder = "", mode = "", screen = "", cameraName = "", exportName = "";
  boolean starred, busy, smart = true;
  LinearLayout root, rows;
  Board board;
  PhotoEdit photo;

  SharedPreferences prefs;

  interface Job {
    void run() throws Exception;
  }

  interface Pick {
    void call(int i);
  }

  interface Enter {
    void call(String value);
  }

  int dp(float v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  int dim(int n) {
    return n < 0 ? n : dp(n);
  }

  LinearLayout box(boolean horizontal) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(horizontal ? 0 : 1);
    v.setGravity(horizontal ? Gravity.CENTER_VERTICAL : Gravity.NO_GRAVITY);
    return v;
  }

  void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  void round(View v, int bg, int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(bg);
    g.setCornerRadius(dp(radius));
    v.setBackground(g);
  }

  <T extends View> T add(LinearLayout parent, T v, int w, int h, float weight) {
    parent.addView(v, new LinearLayout.LayoutParams(dim(w), dim(h), weight));
    return v;
  }

  <T extends View> T add(LinearLayout parent, T v, int h) {
    return add(parent, v, MATCH, h, 0);
  }

  void gap(LinearLayout parent, int n) {
    if (parent.getOrientation() == 1) add(parent, new View(this), n);
    else add(parent, new View(this), n, 1, 0);
  }

  TextView label(String s, int sz, int color, boolean bold) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(sz);
    t.setTextColor(color);
    t.setGravity(Gravity.CENTER_VERTICAL);
    if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    t.setIncludeFontPadding(false);
    return t;
  }

  void one(TextView t) {
    t.setMaxLines(1);
    t.setHorizontallyScrolling(false);
    t.setEllipsize(TextUtils.TruncateAt.END);
  }

  void click(View v, Runnable f) {
    v.setOnClickListener(
        x -> {
          if (!busy) f.run();
        });
    if (v instanceof LinearLayout || v instanceof TextView) {
      GradientDrawable mask = new GradientDrawable();
      mask.setColor(WHITE);
      mask.setCornerRadius(dp(14));
      v.setForeground(
          new RippleDrawable(android.content.res.ColorStateList.valueOf(0x250a885d), null, mask));
    }
  }

  TextView button(String s, boolean accent, Runnable f) {
    TextView t = label(s, 14, accent ? WHITE : GREEN, true);
    t.setGravity(Gravity.CENTER);
    one(t);
    pad(t, 12, 0);
    round(t, accent ? GREEN : MINT, 14);
    click(t, f);
    return t;
  }

  LinearLayout icon(String name, int fg, int bg, int size, Runnable action, String desc) {
    LinearLayout v = box(true);
    v.setGravity(Gravity.CENTER);
    round(v, bg, 14);
    v.setContentDescription(desc);
    add(v, new Art(this, name, fg), size, size, 0);
    click(v, action);
    return v;
  }

  void tile(LinearLayout bar, String name, String title, int color, int bg, Runnable f) {
    LinearLayout v = add(bar, box(false), 0, MATCH, 1);
    v.setGravity(Gravity.CENTER);
    LinearLayout a = add(v, icon(name, color, bg, 23, f, title), 44, 42, 0);
    a.setClickable(false);
    gap(v, 6);
    TextView t = label(title, 12, INK, false);
    one(t);
    t.setGravity(Gravity.CENTER);
    add(v, t, 20);
    click(v, f);
  }

  void quick(LinearLayout bar, String name, String title, int color, int bg, Runnable action) {
    LinearLayout row = add(bar, box(true), 0, MATCH, 1);
    row.setGravity(Gravity.CENTER);
    LinearLayout badge = add(row, icon(name, color, bg, 19, action, title), 31, 33, 0);
    badge.setClickable(false);
    gap(row, 5);
    TextView text = label(title, 13, INK, true);
    one(text);
    add(row, text, WRAP, 36, 0);
    click(row, action);
  }

  void start(String next) {
    screen = next;
    if (!next.equals("photo") && !next.equals("replace")) photo = null;
    board = null;
    root.removeAllViews();
    root.setBackgroundColor(PAPER);
  }

  LinearLayout header(String title, Runnable back) {
    LinearLayout h = add(root, box(true), 64);
    pad(h, 12, 0);
    add(h, icon("back", INK, 0, 22, back, "返回"), 40, 42, 0);
    TextView t = add(h, label(title, 18, INK, true), 0, 48, 1);
    one(t);
    gap(h, 8);
    return h;
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  void info(String title, String text) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(text)
        .setPositiveButton("知道了", null)
        .show();
  }

  void choose(String title, String[] items, Pick f) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setItems(items, (d, i) -> f.call(i))
        .setNegativeButton("取消", null)
        .show();
  }

  void confirm(String prompt, Runnable f) {
    new AlertDialog.Builder(this)
        .setMessage(prompt)
        .setPositiveButton("确定", (d, i) -> f.run())
        .setNegativeButton("取消", null)
        .show();
  }

  void input(String title, String value, Enter f) {
    EditText e = new EditText(this);
    e.setSingleLine();
    e.setText(value);
    e.selectAll();
    e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(65)});
    LinearLayout body = box(false);
    pad(body, 20, 8);
    add(body, e, 56);
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setView(body)
        .setPositiveButton("保存", (d, i) -> f.call(e.getText().toString().trim()))
        .setNegativeButton("取消", null)
        .show();
  }

  void work(String text, Job job, Runnable done) {
    if (busy) return;
    busy = true;
    LinearLayout row = box(true);
    pad(row, 24, 22);
    add(row, new ProgressBar(this), 30, 30, 0);
    gap(row, 16);
    status = label(text, 15, INK, false);
    add(row, status, 0, WRAP, 1);
    AlertDialog dlg = new AlertDialog.Builder(this).setView(row).setCancelable(false).show();
    jobs.execute(
        () -> {
          Throwable problem = null;
          try {
            job.run();
          } catch (Throwable e) {
            problem = e;
          }
          Throwable failure = problem;
          runOnUiThread(
              () -> {
                busy = false;
                status = null;
                if (isDestroyed() || isFinishing()) return;
                dlg.dismiss();
                if (failure == null) {
                  done.run();
                  return;
                }
                if (doc != null && doc.pages.isEmpty()) {
                  lib.delete(doc);
                  home();
                }
                String msg =
                    failure instanceof OutOfMemoryError
                        ? "内存不足，请减少一次处理的页数。"
                        : failure instanceof SecurityException
                            ? "请确认文件可以读取，带密码的 PDF 需要先在原应用解锁。"
                            : failure.getMessage();
                info("未完成", msg == null ? "无法处理该文件，请检查文件格式与剩余空间。" : msg);
              });
        });
  }

  void commit(Runnable then) {
    try {
      lib.save(doc);
      then.run();
    } catch (Exception e) {
      info("无法保存", "请检查可用存储空间。");
    }
  }

  protected void onCreate(Bundle state) {
    super.onCreate(state);
    lib = new Library(this);
    prefs = getSharedPreferences("options", 0);
    smart = prefs.getBoolean("auto", true);
    root = box(false);
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
    if (Build.VERSION.SDK_INT >= 30)
      root.setOnApplyWindowInsetsListener(
          (v, i) -> {
            Insets in =
                i.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            root.setPadding(in.left, in.top, in.right, in.bottom);
            return i;
          });
    setContentView(root);
    File[] files = Files.dir(this).listFiles();
    if (files != null)
      for (File f : files)
        if (f.lastModified() < System.currentTimeMillis() - 86400000L) f.delete();
    home();
    if (state != null) {
      String id = state.getString("id", "");
      for (Doc d : docs)
        if (d.id.equals(id)) {
          doc = d;
          index = Math.min(d.pages.size() - 1, state.getInt("idx"));
          detail();
          break;
        }
      cameraName = state.getString("camera", "");
      exportName = state.getString("out", "");
      mode = state.getString("mode", "");
    }
  }

  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putString("id", doc == null ? "" : doc.id);
    b.putInt("idx", index);
    b.putString("camera", cameraName);
    b.putString("out", exportName);
    b.putString("mode", mode);
  }

  protected void onDestroy() {
    jobs.shutdown();
    super.onDestroy();
  }

  public void onBackPressed() {
    if (busy) return;
    if (photo != null) {
      photo.back();
      return;
    }
    if (screen.equals("home")) {
      if (!query.isEmpty() || starred || !folder.isEmpty()) {
        starred = false;
        folder = "";
        query = "";
        home();
      } else super.onBackPressed();
    } else if (screen.equals("detail")) home();
    else if (screen.equals("ink")) confirm("退出手写预览？未保存的笔迹和校对内容将丢失。", this::detail);
    else if (screen.equals("edit") || screen.equals("ocr")) confirm("放弃本次未保存的更改？", this::detail);
    else detail();
  }

  void home() {
    start("home");
    doc = null;
    index = 0;
    mode = "";
    docs = lib.load();
    LinearLayout top = add(root, box(true), 66);
    pad(top, 20, 0);
    add(top, label("青页扫描", 24, INK, true), 0, MATCH, 1);
    TextView badge = label("●  本机离线", 12, GREEN, false);
    pad(badge, 10, 0);
    round(badge, MINT, 14);
    add(top, badge, WRAP, 29, 0);
    gap(top, 7);
    add(top, icon("more", INK, 0, 24, this::settings, "设置"), 38, 44, 0);
    ScrollView scroll = add(root, new ScrollView(this), MATCH, 0, 1);
    scroll.setVerticalScrollBarEnabled(false);
    LinearLayout body = box(false);
    pad(body, 18, 0);
    scroll.addView(body);
    LinearLayout hero = add(body, box(true), 132);
    pad(hero, 18, 6);
    round(hero, 0xff075846, 23);
    LinearLayout left = add(hero, box(false), 0, MATCH, 1);
    left.setGravity(Gravity.CENTER_VERTICAL);
    TextView hint = label(smart ? "智能展平  ·  高清增强" : "保留原图  ·  手动编辑", 12, 0xffbfe4d3, false);
    one(hint);
    add(left, hint, 22);
    gap(left, 8);
    LinearLayout snap = add(left, box(true), WRAP, 44, 0);
    pad(snap, 14, 0);
    round(snap, 0xffd0ffb4, 16);
    add(snap, new Art(this, "camera", 0xff164b39), 22, 22, 0);
    gap(snap, 8);
    add(snap, label("拍照扫描", 16, 0xff164b39, true), WRAP, 42, 0);
    add(hero, new Art(this, "art", WHITE), 114, MATCH, 0);
    click(hero, () -> camera(""));
    gap(body, 13);
    LinearLayout panel = add(body, box(false), 122);
    round(panel, WHITE, 18);
    LinearLayout shortcuts = add(panel, box(true), 61);
    quick(shortcuts, "img", "相册导入", GREEN, MINT, () -> pick("img"));
    quick(shortcuts, "ocr", "识别文字", 0xff375d9a, 0xffe8effb, () -> source("ocr"));
    quick(shortcuts, "pdf", "导入 PDF", 0xffb75732, 0xffffeee6, () -> pick("pdf"));
    LinearLayout moreTools = add(panel, box(true), 61);
    quick(moreTools, "id", "证件复印", 0xff705591, 0xfff1edfa, () -> source("card"));
    quick(moreTools, "ink", "转手写", 0xff985126, 0xffffeedb, () -> InkStudio.pick(this));
    quick(moreTools, "type", "图片改字", 0xff086b57, 0xffd5f4e8, () -> PhotoEdit.pick(this));
    gap(body, 20);
    LinearLayout group = add(body, box(true), 40);
    TextView title =
        add(
            group,
            label(folder.isEmpty() ? (starred ? "我的收藏" : "我的文档") : folder, 19, INK, true),
            0,
            MATCH,
            1);
    one(title);
    TextView filter = label("筛选", 14, GREEN, true);
    pad(filter, 10, 0);
    add(group, filter, WRAP, 40, 0);
    click(filter, this::folders);
    add(
        group,
        icon(
            "sort",
            GRAY,
            0,
            21,
            () ->
                choose(
                    "排列方式",
                    new String[] {"最近编辑", "名称顺序", "页数从多到少"},
                    i -> {
                      sort = i;
                      refresh();
                    }),
            "排序"),
        38,
        40,
        0);
    gap(body, 6);
    LinearLayout find = add(body, box(true), 46);
    round(find, 0xffe9efeb, 14);
    pad(find, 13, 0);
    add(find, new Art(this, "search", GRAY), 18, 18, 0);
    gap(find, 8);
    EditText search = new EditText(this);
    search.setHint("搜索名称、分类或识别文字");
    search.setTextSize(14);
    search.setTextColor(INK);
    search.setHintTextColor(GRAY);
    search.setSingleLine();
    search.setBackground(null);
    search.setText(query);
    add(find, search, 0, MATCH, 1);
    root.setFocusableInTouchMode(true);
    root.requestFocus();
    gap(body, 12);
    rows = add(body, box(false), WRAP);
    refresh();
    search.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

          public void onTextChanged(CharSequence s, int a, int b, int c) {
            query = s.toString();
            refresh();
          }

          public void afterTextChanged(Editable s) {}
        });
  }

  void refresh() {
    rows.removeAllViews();
    if (sort == 1) docs.sort(Comparator.comparing(d -> d.title));
    else if (sort == 2) docs.sort((a, b) -> b.pages.size() - a.pages.size());
    else docs.sort((a, b) -> Long.compare(b.time, a.time));
    for (Doc d : docs) {
      if (starred && !d.star
          || !folder.isEmpty() && !folder.equals(d.folder)
          || !d.matches(query.trim().toLowerCase(Locale.ROOT))) continue;
      LinearLayout row = add(rows, box(true), 88);
      round(row, WHITE, 16);
      pad(row, 13, 9);
      thumb(row, d, d.pages.get(0), 50, 65);
      gap(row, 14);
      LinearLayout meta = add(row, box(false), 0, MATCH, 1);
      meta.setGravity(Gravity.CENTER_VERTICAL);
      TextView name = add(meta, label((d.star ? "★  " : "") + d.title, 16, INK, true), 27);
      one(name);
      TextView sub =
          add(
              meta,
              label(
                  d.pages.size()
                      + " 页   "
                      + date(d.time, "MM-dd HH:mm")
                      + (d.folder.isEmpty() ? "" : "   " + d.folder),
                  12,
                  GRAY,
                  false),
              22);
      one(sub);
      click(
          row,
          () -> {
            doc = d;
            index = 0;
            detail();
          });
      add(
          row,
          icon(
              "more",
              GRAY,
              0,
              20,
              () -> {
                doc = d;
                index = 0;
                actions(true);
              },
              "文档菜单"),
          36,
          42,
          0);
      gap(rows, 9);
    }
    if (rows.getChildCount() == 0) {
      LinearLayout empty = add(rows, box(false), 158);
      empty.setGravity(Gravity.CENTER);
      add(empty, new Art(this, "pages", 0xff76a993), 32, 32, 0);
      gap(empty, 10);
      add(empty, label(docs.isEmpty() ? "从第一份扫描开始" : "没有匹配的文档", 16, INK, true), WRAP, 28, 0);
      add(
          empty,
          label(docs.isEmpty() ? "拍照或导入文件，文档会保存在这里" : "更换关键词或清除筛选", 13, GRAY, false),
          WRAP,
          26,
          0);
    }
    gap(rows, 24);
  }

  void thumb(LinearLayout host, Doc d, Page p, int w, int h) {
    ImageView image = add(host, new ImageView(this), w, h, 0);
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    round(image, PAPER, 5);
    try {
      image.setImageBitmap(decode(lib.file(d, p.view), 160));
    } catch (Exception ignored) {
    }
  }

  void folders() {
    ArrayList<String> values = new ArrayList<>(Arrays.asList("所有文档", "我的收藏"));
    TreeSet<String> cats = new TreeSet<>();
    for (Doc d : docs) if (!d.folder.isEmpty()) cats.add(d.folder);
    values.addAll(cats);
    choose(
        "选择分类",
        values.toArray(new String[0]),
        i -> {
          starred = i == 1;
          folder = i < 2 ? "" : values.get(i);
          home();
        });
  }

  void settings() {
    choose(
        "青页扫描  1.3.0",
        new String[] {
          (smart ? "关闭" : "开启") + "自动裁边、展平和增强", "存储与隐私", "开源组件", "清理临时分享文件", "从加密备份恢复文档"
        },
        i -> {
          if (i == 0) {
            smart = !smart;
            prefs.edit().putBoolean("auto", smart).apply();
            home();
          }
          if (i == 1)
            info(
                "本机存储",
                "没有广告、会员或联网权限。文档保存在应用私有目录。卸载或清除应用数据前，请导出重要文档。\n\n"
                    + "拍照使用系统相机。只有你选择保存、分享或打印时，文件才会交给所选应用。分享临时文件超过一天后会在下次启动时清理。");
          if (i == 2)
            choose(
                "离线组件",
                new String[] {
                  "UVDoc、PP-OCRv4 / RapidOCR、ZXing、Zip4j  ·  Apache 2.0",
                  "ONNX Runtime  ·  MIT",
                  "ONNX Runtime 第三方声明",
                  "PDFBox Android 与字体许可",
                  "UVDoc 模型来源与修改说明",
                  "六款手写字体  ·  SIL OFL 1.1",
                  "图片改字 · Noto Serif SC  ·  SIL OFL 1.1"
                },
                k -> {
                  try (InputStream in =
                      getAssets()
                          .open(
                              new String[] {
                                    "LICENSE.Apache",
                                    "LICENSE.onnx",
                                    "NOTICE.onnx",
                                    "NOTICE.pdfbox",
                                    "NOTICE.UVDoc",
                                    "NOTICE.ink",
                                    "NOTICE.print"
                                  }
                                  [k])) {
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    Exports.transfer(in, data);
                    info("组件许可", data.toString("UTF-8"));
                  } catch (Exception e) {
                    toast("许可文本读取失败");
                  }
                });
          if (i == 3) {
            File[] all = Files.dir(this).listFiles();
            if (all != null) for (File f : all) f.delete();
            toast("已清理临时文件");
          }
          if (i == 4) {
            doc = null;
            Intent choose =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE);
            try {
              startActivityForResult(choose, 14);
            } catch (Exception e) {
              toast("文件选择器不可用");
            }
          }
        });
  }

  void source(String kind) {
    choose(
        kind.equals("card") ? "导入一张或正反两张证件" : "离线识别文字",
        new String[] {"拍照", "从相册选择（可多选）"},
        i -> {
          if (i == 0) camera(kind);
          else pick(kind);
        });
  }

  void prepare(String kind) {
    mode = kind;
    if (screen.equals("home")) doc = null;
  }

  void camera(String kind) {
    prepare(kind);
    cameraName = "camera-" + uid() + ".jpg";
    File tmp = new File(Files.dir(this), cameraName);
    try {
      if (!tmp.createNewFile()) throw new IOException();
      Uri u = Files.uri(tmp);
      Intent it = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
      it.putExtra(MediaStore.EXTRA_OUTPUT, u);
      it.setClipData(ClipData.newRawUri("photo", u));
      it.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
      startActivityForResult(it, 11);
    } catch (Exception e) {
      tmp.delete();
      cameraName = "";
      toast("系统相机不可用，请从相册导入。");
    }
  }

  void pick(String kind) {
    prepare(kind);
    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
    i.setType(kind.equals("pdf") ? "application/pdf" : "image/*");
    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    try {
      startActivityForResult(i, 12);
    } catch (Exception e) {
      toast("系统文件选择器不可用");
    }
  }

  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code == PhotoEdit.PICK || code == PhotoEdit.FONT) {
      if (result == RESULT_OK && data != null && data.getData() != null) {
        if (code == PhotoEdit.PICK) new PhotoEdit(this).open(data.getData());
        else if (photo != null && photo.match != null) photo.loadFont(data.getData());
      }
      return;
    }
    if (code == 15) {
      if (result == RESULT_OK && data != null) InkStudio.files(this, data);
      return;
    }
    File tmp = cameraName.isEmpty() ? null : new File(Files.dir(this), cameraName);
    if (code == 11 && tmp != null) {
      revokeUriPermission(Files.uri(tmp), 3);
      cameraName = "";
    }
    if (result != RESULT_OK) {
      if (code == 11 && tmp != null) tmp.delete();
      if (code == 13 && !exportName.isEmpty()) {
        new File(Files.dir(this), exportName).delete();
        exportName = "";
      }
      return;
    }
    if (code == 14 && data != null && data.getData() != null) {
      Uri selected = data.getData();
      password(
          false,
          pass -> {
            Doc[] created = new Doc[1];
            work(
                "正在恢复文档",
                () -> {
                  File archiveFile = File.createTempFile("restore", ".zip", getCacheDir());
                  try {
                    try (InputStream in = getContentResolver().openInputStream(selected);
                        OutputStream out = new FileOutputStream(archiveFile)) {
                      if (in == null) throw new IOException("文件不可读");
                      Exports.transfer(in, out);
                    }
                    created[0] = Backup.read(lib, archiveFile, pass.toCharArray());
                  } finally {
                    archiveFile.delete();
                  }
                },
                () -> {
                  doc = created[0];
                  index = 0;
                  detail();
                  toast("已恢复为独立文档");
                });
          });
      return;
    }
    if (code == 13) {
      if (data == null || data.getData() == null || exportName.isEmpty()) return;
      File out = new File(Files.dir(this), exportName);
      Uri u = data.getData();
      exportName = "";
      work(
          "正在保存到所选位置",
          () -> {
            try (OutputStream target = getContentResolver().openOutputStream(u, "wt")) {
              if (target == null) throw new IOException("目标位置不可写");
              Exports.copy(out, target);
            }
            out.delete();
          },
          () -> {
            if (photo != null) photo.saved = photo.revision;
            toast("文件已保存");
          });
      return;
    }
    if (code != 11 && code != 12) return;
    ArrayList<Uri> uris = new ArrayList<>();
    if (code == 12 && data != null) {
      ClipData many = data.getClipData();
      if (many != null)
        for (int i = 0; i < many.getItemCount(); i++) uris.add(many.getItemAt(i).getUri());
      else if (data.getData() != null) uris.add(data.getData());
    }
    if (code == 11 && tmp == null || code == 12 && uris.isEmpty()) return;
    if (doc == null) doc = new Doc();
    int before = doc.pages.size();
    String intent = mode;
    mode = "";
    work(
        "正在整理扫描页",
        () -> {
          try {
            boolean flatten = !intent.equals("card");
            if (code == 11) lib.readFile(doc, tmp, false, smart, flatten);
            else
              for (int i = 0; i < uris.size(); i++) {
                String progress = "正在处理  " + (i + 1) + " / " + uris.size();
                if (uris.size() > 1)
                  runOnUiThread(
                      () -> {
                        if (status != null) status.setText(progress);
                      });
                lib.readUri(doc, uris.get(i), smart, flatten);
              }
            if (doc.pages.size() == before) throw new IOException("没有读取到页面");
            lib.save(doc);
          } catch (Exception | OutOfMemoryError e) {
            while (doc.pages.size() > before) doc.pages.remove(before);
            if (before > 0) lib.save(doc);
            throw e;
          } finally {
            if (code == 11 && tmp != null) tmp.delete();
          }
        },
        () -> {
          index = before;
          detail();
          if (intent.equals("ocr")) recognize(true);
          if (intent.equals("card")) {
            if (doc.pages.size() == 1)
              choose(
                  "证件正面已保存",
                  new String[] {"拍摄反面", "从相册添加反面", "仅排版这一面", "先检查裁边"},
                  k -> {
                    if (k == 0) camera("card");
                    if (k == 1) pick("card");
                    if (k == 2) collage(true);
                  });
            else if (doc.pages.size() == 2) collage(true);
            else info("已全部导入", "证件排版使用当前页与下一页。调整页序或裁边后，可在更多工具中选择证件排版。");
          }
        });
  }

  Page current() {
    return doc.pages.get(index);
  }

  void detail() {
    if (doc == null || doc.pages.isEmpty()) {
      home();
      return;
    }
    start("detail");
    index = Math.max(0, Math.min(doc.pages.size() - 1, index));
    LinearLayout top = header(doc.title, this::home);
    click(top.getChildAt(1), () -> actions(false));
    add(top, icon("more", GRAY, 0, 21, () -> actions(false), "文档操作"), 40, 44, 0);
    add(top, button("导出", true, this::exportMenu), WRAP, 40, 0);
    LinearLayout stage = add(root, box(false), MATCH, 0, 1);
    stage.setBackgroundColor(0xffe3eae6);
    try {
      board =
          add(
              stage,
              new Board(this, decode(lib.file(doc, current().view), Math.min(MAX, 3000))),
              MATCH,
              0,
              1);
    } catch (Exception e) {
      add(stage, label("页面无法读取", 15, GRAY, false), 64);
    }
    LinearLayout strip = add(root, box(true), 62);
    strip.setGravity(Gravity.CENTER);
    pad(strip, 10, 0);
    add(
        strip,
        icon(
            "back",
            index == 0 ? 0xffb7c6bd : GREEN,
            0,
            19,
            () -> {
              if (index > 0) {
                index--;
                detail();
              }
            },
            "上一页"),
        44,
        46,
        0);
    TextView indicator = label((index + 1) + "  /  " + doc.pages.size(), 15, INK, true);
    indicator.setGravity(Gravity.CENTER);
    add(strip, indicator, 80, 44, 0);
    click(indicator, this::pages);
    LinearLayout next =
        add(
            strip,
            icon(
                "back",
                index == doc.pages.size() - 1 ? 0xffb7c6bd : GREEN,
                0,
                19,
                () -> {
                  if (index < doc.pages.size() - 1) {
                    index++;
                    detail();
                  }
                },
                "下一页"),
            44,
            46,
            0);
    next.setRotation(180);
    gap(strip, 12);
    add(strip, button("＋ 加页", false, this::appendMenu), WRAP, 40, 0);
    LinearLayout bar = add(root, box(true), 92);
    bar.setBackgroundColor(WHITE);
    tile(bar, "crop", "裁剪增强", GREEN, MINT, () -> edit("crop"));
    tile(bar, "ink", "签名批注", GREEN, MINT, () -> edit("mark"));
    tile(bar, "ocr", "提取文字", GREEN, MINT, this::ocrMenu);
    tile(bar, "pages", "页面", GREEN, MINT, this::pages);
    tile(bar, "grid", "工具", GREEN, MINT, this::toolsMenu);
  }

  void actions(boolean fromHome) {
    Runnable after =
        () -> {
          if (fromHome) home();
          else detail();
        };
    choose(
        doc.title,
        new String[] {"重命名", doc.star ? "取消收藏" : "添加收藏", "设置分类", "合并其他文档到末尾", "加密备份此文档", "删除文档"},
        i -> {
          if (i == 0)
            input(
                "重命名",
                doc.title,
                s -> {
                  if (!s.isEmpty()) {
                    doc.title = s;
                    commit(after);
                  }
                });
          if (i == 1) {
            doc.star = !doc.star;
            commit(after);
          }
          if (i == 2)
            input(
                "输入分类名称，留空移除",
                doc.folder,
                s -> {
                  doc.folder = s;
                  commit(after);
                });
          if (i == 3) merge();
          if (i == 4)
            password(
                true,
                pass -> {
                  String name =
                      "青页备份-" + date(System.currentTimeMillis(), "yyyyMMdd-HHmmss") + ".zip";
                  File dst = new File(Files.dir(this), uid().substring(0, 8) + "_" + name);
                  work(
                      "正在备份原图和文档",
                      () -> Backup.write(lib, doc, dst, pass.toCharArray()),
                      () -> {
                        exportName = dst.getName();
                        try {
                          startActivityForResult(
                              new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                  .addCategory(Intent.CATEGORY_OPENABLE)
                                  .setType("application/zip")
                                  .putExtra(Intent.EXTRA_TITLE, name),
                              13);
                        } catch (Exception e) {
                          dst.delete();
                          toast("文件选择器不可用");
                        }
                      });
                });
          if (i == 5)
            confirm(
                "删除整份文档及全部页面？此操作无法撤销。",
                () -> {
                  lib.delete(doc);
                  home();
                });
        });
  }

  void password(boolean create, Enter next) {
    password(create, false, next);
  }

  void password(boolean create, boolean pdf, Enter next) {
    LinearLayout form = box(false);
    pad(form, 22, 12);
    TextView note =
        label(
            pdf
                ? "阅读此 PDF 需要密码，请妥善保管。密码只用于本次导出。"
                : create ? "备份包含原图、编辑页和识别文字，包括遮盖前的内容。请妥善保管密码。" : "请选择青页生成的加密备份。恢复后将新建文档。",
            14,
            GRAY,
            false);
    add(form, note, WRAP);
    gap(form, 8);
    EditText a = new EditText(this), b = new EditText(this);
    for (EditText e : new EditText[] {a, b}) {
      e.setSingleLine(true);
      e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }
    add(form, a, 52);
    a.setHint(create ? "密码，至少 8 个字符" : "备份密码");
    if (create) {
      add(form, b, 52);
      b.setHint("再次输入密码");
    }
    AlertDialog dlg =
        new AlertDialog.Builder(this)
            .setTitle(pdf ? "PDF 打开密码" : create ? "加密备份" : "恢复备份")
            .setView(form)
            .setPositiveButton("继续", null)
            .setNegativeButton("取消", null)
            .show();
    dlg.getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              String pass = a.getText().toString();
              if (pass.length() < 8) {
                a.setError("至少输入 8 个字符");
                return;
              }
              if (create && !b.getText().toString().equals(pass)) {
                b.setError("两次密码不一致");
                return;
              }
              dlg.dismiss();
              next.call(pass);
            });
  }

  void appendMenu() {
    choose(
        "添加页面",
        new String[] {"拍照", "从相册导入", "追加 PDF", "合并已有文档"},
        i -> {
          if (i == 0) camera("");
          if (i == 1) pick("img");
          if (i == 2) pick("pdf");
          if (i == 3) merge();
        });
  }

  void merge() {
    ArrayList<Doc> others = lib.load();
    others.removeIf(d -> d.id.equals(doc.id));
    if (others.isEmpty()) {
      toast("还没有其他文档");
      return;
    }
    String[] labels = new String[others.size()];
    for (int i = 0; i < labels.length; i++)
      labels[i] = others.get(i).title + "  ·  " + others.get(i).pages.size() + " 页";
    choose(
        "选择要追加的文档",
        labels,
        i -> {
          Doc selected = others.get(i);
          int n = doc.pages.size();
          work(
              "合并页面",
              () -> {
                try {
                  for (Page p : selected.pages) lib.duplicate(selected, doc, p);
                  lib.save(doc);
                } catch (Exception e) {
                  while (doc.pages.size() > n) doc.pages.remove(n);
                  throw e;
                }
              },
              () -> {
                index = n;
                detail();
              });
        });
  }

  void pages() {
    start("pages");
    LinearLayout title = header("页面管理", this::detail);
    add(title, button("加页", true, this::appendMenu), WRAP, 40, 0);
    ScrollView s = add(root, new ScrollView(this), MATCH, 0, 1);
    LinearLayout list = box(false);
    pad(list, 15, 6);
    s.addView(list);
    for (int k = 0; k < doc.pages.size(); k++) {
      final int i = k;
      Page p = doc.pages.get(i);
      LinearLayout row = add(list, box(true), 93);
      pad(row, 12, 8);
      round(row, i == index ? MINT : WHITE, 15);
      thumb(row, doc, p, 51, 72);
      gap(row, 12);
      add(row, label("第 " + (i + 1) + " 页", 15, INK, true), 0, 42, 1);
      click(
          row,
          () -> {
            index = i;
            detail();
          });
      for (int j : new int[] {-1, 1}) {
        int target = i + j;
        LinearLayout key =
            add(
                row,
                icon(
                    "back",
                    target < 0 || target >= doc.pages.size() ? 0xffbaccbf : GREEN,
                    0,
                    18,
                    () -> {
                      if (target < 0 || target >= doc.pages.size()) return;
                      Collections.swap(doc.pages, i, target);
                      index = target;
                      commit(this::pages);
                    },
                    j < 0 ? "上移" : "下移"),
                40,
                44,
                0);
        key.setRotation(j < 0 ? 90 : -90);
      }
      add(row, icon("more", INK, 0, 20, () -> pageMenu(i), "页面操作"), 40, 44, 0);
      if (i == index) s.post(() -> s.scrollTo(0, Math.max(0, row.getTop() - dp(130))));
      gap(list, 10);
    }
  }

  void pageMenu(int i) {
    Page p = doc.pages.get(i);
    choose(
        "第 " + (i + 1) + " 页",
        new String[] {"复制到末尾", "另存为独立文档", "从本页开始拆分", "删除本页"},
        k -> {
          if (k == 0)
            work(
                "复制页面",
                () -> {
                  lib.duplicate(doc, doc, p);
                  lib.save(doc);
                },
                () -> {
                  index = doc.pages.size() - 1;
                  pages();
                });
          if (k == 1 || k == 2) {
            if (k == 2 && i == 0) {
              toast("请从第 2 页或后续页面拆分");
              return;
            }
            Doc n = new Doc();
            n.title = doc.title + " · " + (i + 1);
            n.folder = doc.folder;
            work(
                "保存新文档",
                () -> {
                  if (k == 1) lib.duplicate(doc, n, p);
                  else
                    for (int a = i; a < doc.pages.size(); a++)
                      lib.duplicate(doc, n, doc.pages.get(a));
                  lib.save(n);
                  if (k == 2) {
                    doc.pages.subList(i, doc.pages.size()).clear();
                    lib.save(doc);
                  }
                },
                () -> {
                  doc = n;
                  index = 0;
                  detail();
                });
          }
          if (k == 3)
            confirm(
                doc.pages.size() == 1 ? "这是最后一页，确认删除整份文档？" : "删除这一页？",
                () -> {
                  doc.pages.remove(i);
                  if (doc.pages.isEmpty()) {
                    lib.delete(doc);
                    home();
                  } else {
                    index = Math.min(i, doc.pages.size() - 1);
                    commit(this::pages);
                  }
                });
        });
  }

  void toolsMenu() {
    choose(
        "文档工具",
        new String[] {
          "添加文字水印",
          "证件排版到 A4",
          "全篇拼成长图",
          "书籍左右分页",
          "识别二维码或条码",
          "批量增强",
          "恢复本页原图",
          "打印",
          "高清重扫（使用原图）",
          "转手写",
          "图片改字 · 当前页"
        },
        i -> {
          if (i == 0)
            input(
                "水印文字",
                "仅供本次办理使用",
                s -> {
                  if (!s.isEmpty())
                    choose("添加水印", new String[] {"当前页", "全部页面"}, k -> watermark(s, k == 1));
                });
          if (i == 1) collage(true);
          if (i == 2) collage(false);
          if (i == 3) splitBook();
          if (i == 4) barcode();
          if (i == 5)
            choose(
                "应用到全部页面",
                new String[] {"自动增强", "灰度", "黑白文档", "鲜明", "消除彩色笔迹"},
                n ->
                    confirm(
                        "将处理当前图片并清除旧识别文字，仍可逐页恢复原图。",
                        () ->
                            work(
                                "批量处理",
                                () -> {
                                  for (Page p : doc.pages) {
                                    Bitmap b = decode(lib.file(doc, p.view), MAX),
                                        v = fix(b, Vision.full(), n + 1);
                                    b.recycle();
                                    lib.change(doc, p, v);
                                    v.recycle();
                                  }
                                },
                                this::detail)));
          if (i == 6)
            confirm(
                "恢复本页导入时的图片？本页批注与识别结果会一并清除。",
                () -> {
                  Page p = current();
                  p.view = p.raw;
                  p.text = "";
                  p.lines.clear();
                  commit(this::detail);
                });
          if (i == 7) produce("pdf", false, false, true, 2);
          if (i == 9)
            choose("转手写", new String[] {"仅当前页", "整份文档"}, k -> InkStudio.existing(this, k == 1));
          if (i == 10) new PhotoEdit(this).open(null);
          if (i == 8) choose("高清重扫", new String[] {"仅当前页", "整份文档"}, k -> rescan(k == 1));
        });
  }

  void rescan(boolean all) {
    Doc original = doc;
    ArrayList<Page> use = new ArrayList<>(all ? doc.pages : Collections.singletonList(current()));
    Doc[] result = new Doc[1];
    confirm(
        "从保存的原图重扫 " + use.size() + " 页并另存副本。副本不含之前的遮挡、裁剪、批注和识别文字，可能显示隐私信息。原文档会保留。",
        () ->
            work(
                "正在从原图重扫 " + use.size() + " 页",
                () -> result[0] = lib.rescan(original, use),
                () -> {
                  doc = result[0];
                  index = 0;
                  detail();
                }));
  }

  void collage(boolean card) {
    ArrayList<Page> use =
        new ArrayList<>(
            card ? doc.pages.subList(index, Math.min(doc.pages.size(), index + 2)) : doc.pages);
    Doc n = new Doc();
    n.title = (card ? "证件复印 " : "长图 ") + date(n.time, "MM-dd HH:mm");
    Runnable go =
        () ->
            work(
                "正在排版",
                () -> {
                  lib.append(n, lib.collage(doc, use, card), false);
                  lib.save(n);
                },
                () -> {
                  doc = n;
                  index = 0;
                  detail();
                });
    if (card) confirm("将从当前页起的 " + use.size() + " 页缩放到标准卡片尺寸，另存为一张 A4。请先裁去证件周围的背景。", go);
    else go.run();
  }

  void splitBook() {
    work(
        "正在左右分页",
        () -> {
          Bitmap b = decode(lib.file(doc, current().view), MAX);
          int w = b.getWidth() / 2;
          Bitmap a = Bitmap.createBitmap(b, 0, 0, w, b.getHeight()),
              r = Bitmap.createBitmap(b, w, 0, b.getWidth() - w, b.getHeight());
          Page left = new Page(lib.store(doc, a)), right = new Page(lib.store(doc, r));
          a.recycle();
          r.recycle();
          b.recycle();
          doc.pages.add(index + 1, left);
          doc.pages.add(index + 2, right);
          lib.save(doc);
        },
        () -> {
          index++;
          pages();
          toast("已插入左右两页，原书页也已保留");
        });
  }

  void watermark(String text, boolean all) {
    work(
        "正在添加水印",
        () -> {
          for (Page p : all ? doc.pages : Collections.singletonList(current())) {
            Bitmap b = decode(lib.file(doc, p.view), MAX),
                v = b.copy(Bitmap.Config.ARGB_8888, true);
            b.recycle();
            Canvas c = new Canvas(v);
            Paint a = new Paint(Paint.ANTI_ALIAS_FLAG);
            int w = v.getWidth(), h = v.getHeight();
            a.setColor(0x542e4545);
            a.setTextAlign(Paint.Align.CENTER);
            a.setTextSize(w * .058f);
            if (a.measureText(text) > w * .7f)
              a.setTextSize(a.getTextSize() * w * .7f / a.measureText(text));
            c.rotate(-32, w / 2f, h / 2f);
            for (int row = -5; row <= 5; row++)
              for (int col = -2; col <= 2; col++)
                c.drawText(
                    text,
                    w * .5f + col * w * .84f + (row % 2) * w * .34f,
                    h * .5f + row * h * .20f,
                    a);
            lib.change(doc, p, v);
            v.recycle();
          }
        },
        this::detail);
  }

  void barcode() {
    String[] value = {""};
    work(
        "读取二维码与条码",
        () -> {
          Bitmap b = decode(lib.file(doc, current().view), 1800);
          int w = b.getWidth(), h = b.getHeight();
          RGBLuminanceSource src = new RGBLuminanceSource(w, h, pixels(b));
          b.recycle();
          try {
            value[0] =
                new MultiFormatReader()
                    .decode(
                        new BinaryBitmap(new HybridBinarizer(src)),
                        Collections.singletonMap(DecodeHintType.TRY_HARDER, true))
                    .getText();
          } catch (NotFoundException e) {
            throw new IOException("未找到清晰条码，可试着裁剪或恢复原图。");
          }
        },
        () ->
            new AlertDialog.Builder(this)
                .setTitle("识别内容")
                .setMessage(value[0])
                .setPositiveButton("复制", (d, i) -> copyText(value[0]))
                .setNegativeButton("关闭", null)
                .show());
  }

  int chosen;
  boolean fromRaw;

  void edit(String kind) {
    boolean crop = kind.equals("crop");
    fromRaw = false;
    chosen = crop ? 0 : 1;
    start("edit");
    LinearLayout h = header(crop ? "裁剪与增强" : "签名与批注", this::onBackPressed);
    if (crop) {
      add(h, button("预览", false, this::previewEdit), WRAP, 41, 0);
      gap(h, 6);
    }
    add(h, button("保存", true, () -> saveEdit(crop)), WRAP, 41, 0);
    TextView guide = label(crop ? "拖动四个角校正透视，左右滑动下方工具栏" : "在纸上书写或框选，遮盖会覆盖图像", 13, GRAY, false);
    guide.setGravity(Gravity.CENTER);
    add(root, guide, 36);
    try {
      Bitmap b = decode(lib.file(doc, current().view), MAX);
      board = add(root, new Board(this, b), MATCH, 0, 1);
      board.setBackgroundColor(0xffdce5e1);
      if (crop) board.q = Vision.full();
      else board.tool = 1;
    } catch (Exception e) {
      detail();
      toast("图片读取失败");
      return;
    }
    LinearLayout controls = add(root, box(true), 60);
    controls.setGravity(Gravity.CENTER);
    if (crop) {
      add(
          controls,
          button(
              "自动找边",
              false,
              () -> {
                work(
                    "在原图上查找纸张",
                    () -> {
                      Bitmap b = decode(lib.file(doc, current().raw), MAX);
                      float[] q = Vision.detect(pixels(b), b.getWidth(), b.getHeight());
                      autoImage = b;
                      autoQ = q;
                    },
                    () -> {
                      fromRaw = true;
                      board.image = autoImage;
                      autoImage = null;
                      board.q = autoQ;
                      board.invalidate();
                      guide.setText("已切到导入原图，可手动修正裁边位置");
                    });
              }),
          WRAP,
          40,
          0);
      gap(controls, 8);
      add(
          controls,
          button(
              "全图",
              false,
              () -> {
                board.q = Vision.full();
                board.invalidate();
              }),
          WRAP,
          40,
          0);
      gap(controls, 8);
      add(
          controls,
          button(
              "旋转 90°",
              false,
              () -> {
                Matrix m = new Matrix();
                m.postRotate(90);
                Bitmap b = board.image;
                board.image = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                board.q = Vision.full();
                board.invalidate();
              }),
          WRAP,
          40,
          0);
    } else {
      add(
          controls,
          button(
              "撤销",
              false,
              () -> {
                if (!board.strokes.isEmpty()) board.strokes.remove(board.strokes.size() - 1);
                board.invalidate();
              }),
          WRAP,
          40,
          0);
      gap(controls, 8);
      add(
          controls,
          button(
              "清空本次笔迹",
              false,
              () -> {
                board.strokes.clear();
                board.invalidate();
              }),
          WRAP,
          40,
          0);
    }
    HorizontalScrollView sc = add(root, new HorizontalScrollView(this), 75);
    LinearLayout line = box(true);
    pad(line, 14, 6);
    sc.addView(line);
    String[] labels =
        crop
            ? new String[] {"原色", "增强", "灰度", "黑白", "鲜明", "去彩笔", "反色"}
            : new String[] {"签字笔", "红笔", "荧光笔", "黑色遮盖", "白色擦除"};
    TextView[] buttons = new TextView[labels.length];
    for (int i = 0; i < labels.length; i++) {
      int k = i;
      buttons[i] =
          add(
              line,
              button(
                  labels[i],
                  i == 0,
                  () -> {
                    for (int j = 0; j < buttons.length; j++) {
                      round(buttons[j], j == k ? GREEN : MINT, 12);
                      buttons[j].setTextColor(j == k ? WHITE : GREEN);
                    }
                    if (crop) {
                      chosen = k;
                      guide.setText("已选「" + labels[k] + "」，保存后应用到框内区域");
                    } else board.tool = k + 1;
                  }),
              WRAP,
              45,
              0);
      gap(line, 7);
    }
  }

  void previewEdit() {
    if (!Vision.valid(board.q)) {
      toast("四个角不能交叉或过于接近");
      return;
    }
    Bitmap[] preview = new Bitmap[1];
    work(
        "正在预览裁剪效果",
        () -> {
          Bitmap b = board.image;
          int width = b.getWidth(), height = b.getHeight();
          float ratio = Math.min(1, 1500f / Math.max(width, height));
          Bitmap small =
              Bitmap.createScaledBitmap(
                  b,
                  Math.max(1, Math.round(width * ratio)),
                  Math.max(1, Math.round(height * ratio)),
                  true);
          preview[0] = fix(small, board.q, chosen);
          if (small != b) small.recycle();
        },
        () -> {
          Board zoom = new Board(this, preview[0]);
          zoom.setMinimumHeight((int) (root.getHeight() * .60));
          new AlertDialog.Builder(this)
              .setTitle("效果预览")
              .setView(zoom)
              .setNegativeButton("继续编辑", null)
              .setPositiveButton("保存", (dlg, k) -> saveEdit(true))
              .show();
        });
  }

  Bitmap autoImage;
  float[] autoQ;

  void saveEdit(boolean crop) {
    if (crop && !Vision.valid(board.q)) {
      toast("四个角不能交叉或过于接近");
      return;
    }
    if (!crop && board.strokes.isEmpty()) {
      detail();
      return;
    }
    Runnable go =
        () ->
            work(
                "正在保存页面",
                () -> {
                  Bitmap v = crop ? fix(board.image, board.q, chosen) : board.painted();
                  lib.change(doc, current(), v);
                  v.recycle();
                },
                this::detail);
    if (fromRaw) confirm("将使用导入原图重新裁剪，覆盖本页已有的图像编辑。", go);
    else go.run();
  }

  void ocrMenu() {
    if (!current().text.isEmpty())
      choose(
          "文字识别",
          new String[] {"查看和编辑本页文字", "重新识别本页", "识别全文未处理的页面"},
          i -> {
            if (i == 0) textPage();
            else recognize(i == 2);
          });
    else if (doc.pages.size() == 1) recognize(false);
    else choose("离线识别", new String[] {"识别本页", "识别全文未处理的页面"}, i -> recognize(i == 1));
  }

  void recognize(boolean all) {
    work(
        all ? "正在离线识别全文" : "正在离线识别本页",
        () -> lib.ocr(doc, all ? doc.pages : Collections.singletonList(current()), all),
        () -> {
          if (all && current().text.isEmpty())
            for (int i = 0; i < doc.pages.size(); i++)
              if (!doc.pages.get(i).text.isEmpty()) {
                index = i;
                break;
              }
          textPage();
        });
  }

  void copyText(String s) {
    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
        .setPrimaryClip(ClipData.newPlainText("识别文字", s));
    toast("已复制");
  }

  void textPage() {
    start("ocr");
    Page p = current();
    LinearLayout h = header("第 " + (index + 1) + " 页文字", this::onBackPressed);
    EditText ed = new EditText(this);
    SpannableString editable = new SpannableString(p.text);
    int step =
        Math.min(
            dp(104),
            Math.max(dp(70), (getResources().getDisplayMetrics().widthPixels - dp(72)) / 3));
    for (int tab = 1; tab <= 8; tab++) {
      editable.setSpan(
          new android.text.style.TabStopSpan.Standard(step * tab),
          0,
          editable.length(),
          Spanned.SPAN_INCLUSIVE_INCLUSIVE);
    }
    ed.setText(editable);
    ed.setGravity(Gravity.TOP);
    ed.setHint("未识别到文字。可手动输入，或返回后旋转、增强图片再试。");
    ed.setTextColor(INK);
    ed.setTextSize(17);
    ed.setLineSpacing(dp(5), 1);
    round(ed, WHITE, 18);
    pad(ed, 16, 18);
    add(
        h,
        button(
            "保存",
            true,
            () -> {
              String s = ed.getText().toString();
              if (!s.equals(p.text)) p.setText(s);
              commit(this::detail);
            }),
        WRAP,
        42,
        0);
    LinearLayout body = add(root, box(false), MATCH, 0, 1);
    pad(body, 16, 8);
    add(body, ed, MATCH, 0, 1);
    add(body, label("请核对识别结果。表格列用制表符或两个空格分隔。", 12, GRAY, false), 46);
    LinearLayout bar = add(body, box(true), 50);
    add(bar, button("复制本页", false, () -> copyText(ed.getText().toString())), 0, 44, 1);
    gap(bar, 8);
    add(
        bar,
        button(
            "复制全文",
            false,
            () -> {
              StringBuilder text = new StringBuilder();
              for (Page v : doc.pages) {
                if (text.length() > 0) text.append("\n\n");
                text.append(v == p ? ed.getText().toString() : v.text);
              }
              copyText(text.toString());
            }),
        0,
        44,
        1);
    gap(bar, 8);
    add(
        bar,
        button(
            "导出",
            true,
            () -> {
              String s = ed.getText().toString();
              if (!s.equals(p.text)) p.setText(s);
              commit(this::exportMenu);
            }),
        0,
        44,
        1);
  }

  void exportMenu() {
    choose(
        "导出文档",
        new String[] {
          "PDF  ·  保留图像和已有文字层",
          "双层 PDF  ·  先识别全文",
          "JPG  ·  当前页",
          "ZIP  ·  全部图片",
          "Word  ·  识别文字",
          "Excel  ·  按行列整理",
          "TXT  ·  纯文字",
          "打印",
          "Word  ·  保留笔迹（整页图片）"
        },
        i -> {
          String type =
              new String[] {"pdf", "pdf", "jpg", "zip", "docx", "xlsx", "txt", "pdf", "pageword"}
                  [i];
          if (i == 7) {
            produce(type, false, false, true, 2);
            return;
          }
          if (type.equals("pdf")) {
            choose(
                "PDF 版式",
                new String[] {"A4 高清", "A4 压缩", "按图片比例"},
                k -> destination(type, i == 1, k == 1, k != 2));
          } else destination(type, i >= 4 && i <= 6, false, true);
        });
  }

  void destination(String type, boolean ocr, boolean small, boolean a4) {
    String[] choices =
        type.equals("pdf")
            ? new String[] {"保存到文件", "分享给其他应用", "设密码并保存 PDF", "设密码并分享 PDF"}
            : new String[] {"保存到文件", "分享给其他应用"};
    choose(
        "选择去向",
        choices,
        i -> {
          if (i < 2) produce(type, ocr, small, a4, i);
          else password(true, true, pass -> produce(type, ocr, small, a4, i - 2, pass));
        });
  }

  void produce(String type, boolean ocr, boolean small, boolean a4, int action) {
    produce(type, ocr, small, a4, action, null);
  }

  void produce(String type, boolean ocr, boolean small, boolean a4, int action, String pass) {
    String title = doc.title.replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|]", "_").trim();
    if (title.length() > 50) title = title.substring(0, 50);
    String name =
        title
            + (type.equals("jpg") ? "_" + (index + 1) : "")
            + "."
            + (type.equals("pageword") ? "docx" : type);
    File dest = new File(Files.dir(this), uid().substring(0, 8) + "_" + name);
    boolean[] blank = {false};
    work(
        ocr ? "正在离线识别并导出" : "正在生成文件",
        () -> {
          ArrayList<File> temps = new ArrayList<>();
          try {
            if (ocr) lib.ocr(doc, doc.pages, true);
            ArrayList<Exports.Page> ps = new ArrayList<>();
            for (Page p : type.equals("jpg") ? Collections.singletonList(current()) : doc.pages) {
              File f = lib.file(doc, p.view);
              if (small) {
                Bitmap b = decode(f, 1440);
                f = File.createTempFile("small", ".jpg", getCacheDir());
                temps.add(f);
                jpg(b, f, 66);
                b.recycle();
              }
              BitmapFactory.Options opt = new BitmapFactory.Options();
              opt.inJustDecodeBounds = true;
              BitmapFactory.decodeFile(f.getPath(), opt);
              if (opt.outWidth <= 0 || opt.outHeight <= 0) throw new IOException("有页面图片无法读取");
              if (ocr && p.text.trim().isEmpty()) blank[0] = true;
              ps.add(new Exports.Page(f, opt.outWidth, opt.outHeight, p.text, p.lines));
            }
            if (pass == null) Exports.write(dest, ps, type, a4);
            else {
              File plain = File.createTempFile("plain", ".pdf", getCacheDir());
              temps.add(plain);
              Exports.write(plain, ps, type, a4);
              PdfTools.protect(this, plain, dest, pass);
            }
          } catch (Exception e) {
            dest.delete();
            throw e;
          } finally {
            for (File f : temps) f.delete();
          }
        },
        () -> {
          if (blank[0]) toast("有页面未识别出文字，请检查导出结果");
          try {
            if (action == 0) {
              exportName = dest.getName();
              Intent save =
                  new Intent(Intent.ACTION_CREATE_DOCUMENT)
                      .addCategory(Intent.CATEGORY_OPENABLE)
                      .setType(Files.mime(name))
                      .putExtra(Intent.EXTRA_TITLE, name);
              startActivityForResult(save, 13);
            } else if (action == 1) {
              Uri u = Files.uri(dest);
              Intent send =
                  new Intent(Intent.ACTION_SEND)
                      .setType(Files.mime(name))
                      .putExtra(Intent.EXTRA_STREAM, u)
                      .putExtra(Intent.EXTRA_SUBJECT, name);
              send.setClipData(ClipData.newRawUri(name, u));
              send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
              startActivity(Intent.createChooser(send, "分享文件"));
            } else print(dest, name);
          } catch (Exception e) {
            toast("系统没有可处理该文件的应用");
          }
        });
  }

  void print(File pdf, String title) {
    PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
    pm.print(
        title,
        new PrintDocumentAdapter() {
          public void onLayout(
              PrintAttributes old,
              PrintAttributes attrs,
              CancellationSignal signal,
              LayoutResultCallback cb,
              Bundle extras) {
            if (signal.isCanceled()) {
              cb.onLayoutCancelled();
              return;
            }
            cb.onLayoutFinished(
                new PrintDocumentInfo.Builder(title)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build(),
                true);
          }

          public void onWrite(
              PageRange[] ranges,
              ParcelFileDescriptor fd,
              CancellationSignal signal,
              WriteResultCallback cb) {
            if (signal.isCanceled()) {
              cb.onWriteCancelled();
              return;
            }
            try (OutputStream o = new ParcelFileDescriptor.AutoCloseOutputStream(fd)) {
              Exports.copy(pdf, o);
              cb.onWriteFinished(new PageRange[] {PageRange.ALL_PAGES});
            } catch (IOException e) {
              cb.onWriteFailed("打印文件写入失败");
            }
          }
        },
        null);
  }
}
