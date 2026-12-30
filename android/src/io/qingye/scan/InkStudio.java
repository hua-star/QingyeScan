package io.qingye.scan;

import static io.qingye.scan.Ink.*;
import static io.qingye.scan.Main.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

final class InkStudio {
  private final Main a;
  final ArrayList<Source> sources;
  Ink ink;
  ArrayList<Sheet> pages;
  int index;
  private Bitmap preview;
  private TextView pageLabel, zoom, save;
  private final TextView[] styles = new TextView[STYLES.length], options = new TextView[4];
  private ProgressBar loading;

  InkStudio(Main main, ArrayList<Source> content) {
    a = main;
    sources = content;
  }

  static void pick(Main a) {
    a.choose(
        "转手写",
        new String[] {"导入 PDF、Word 或图片（可多选）", "输入或粘贴文字"},
        i -> {
          if (i == 0) {
            Intent intent =
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    .putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        new String[] {
                          "image/*",
                          "application/pdf",
                          "application/msword",
                          "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                          "application/octet-stream"
                        });
            try {
              a.startActivityForResult(intent, 15);
            } catch (ActivityNotFoundException ex) {
              a.toast("未找到系统文件选择器");
            }
          } else
            editor(
                a,
                "输入或粘贴文字",
                "",
                text -> {
                  ArrayList<Source> sources = new ArrayList<>();
                  sources.add(new Source(text));
                  new InkStudio(a, sources).open(() -> {});
                });
        });
  }

  static void files(Main a, Intent data) {
    ArrayList<Uri> list = new ArrayList<>();
    ClipData clip = data.getClipData();
    if (clip != null) {
      for (int i = 0; i < clip.getItemCount(); i++) {
        Uri u = clip.getItemAt(i).getUri();
        if (u != null) list.add(u);
      }
    } else if (data.getData() != null) list.add(data.getData());
    if (list.isEmpty()) return;
    InkInput input = new InkInput(a);
    new InkStudio(a, input.sources).open(() -> input.uris(list));
  }

  static void existing(Main a, boolean all) {
    InkInput input = new InkInput(a);
    new InkStudio(a, input.sources).open(() -> input.existing(all));
  }

  static void editor(Main a, String title, String initial, Main.Enter done) {
    EditText edit = new EditText(a);
    edit.setTextSize(17);
    edit.setTextColor(INK);
    edit.setGravity(Gravity.TOP | Gravity.START);
    edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    edit.setMinLines(5);
    edit.setMaxLines(14);
    edit.setHint("在这里输入中文，可换行分段");
    edit.setText(initial);
    LinearLayout area = a.box(false);
    a.pad(area, 20, 10);
    a.add(area, edit, WRAP);
    AlertDialog dialog =
        new AlertDialog.Builder(a)
            .setTitle(title)
            .setView(area)
            .setNegativeButton("取消", null)
            .setPositiveButton("预览", null)
            .show();
    dialog
        .getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              String text = edit.getText().toString();
              if (text.trim().isEmpty()) {
                edit.setError("请输入文字");
                return;
              }
              if (text.length() > 260000) {
                edit.setError("内容过长，请分段输入");
                return;
              }
              dialog.dismiss();
              done.call(text);
            });
  }

  void open(Main.Job read) {
    a.work(
        "正在读取文字并排版…",
        () -> {
          read.run();
          ink = new Ink(a);
          for (int k = 0; k < STYLES.length; k++) ink.face(k);
          pages = ink.plan(sources);
          preview = ink.render(pages.get(0), 0);
        },
        () -> {
          screen();
          int empty = 0;
          for (Source s : sources) if (s.text.trim().isEmpty()) empty++;
          if (empty > 0) a.info("有 " + empty + " 页未读到文字", "已保留对应空页。翻到该页后可点「校对文字」补充内容。");
        });
  }

  private TextView link(LinearLayout parent, String title, Runnable action) {
    TextView t = a.add(parent, a.label(title, 13, GREEN, true), 0, 46, 1);
    t.setGravity(Gravity.CENTER);
    a.one(t);
    a.click(t, action);
    return t;
  }

  void screen() {
    a.start("ink");
    LinearLayout h = a.header("转手写", a::onBackPressed);
    a.add(h, a.button("校对文字", false, this::edit), WRAP, 40, 0);
    a.gap(h, 7);
    save = a.add(h, a.button("保存副本", true, this::save), WRAP, 40, 0);
    LinearLayout stage = a.add(a.root, a.box(false), MATCH, 0, 1);
    stage.setBackgroundColor(0xffe0e9e5);
    a.board = a.add(stage, new Board(a, preview), MATCH, 0, 1);
    loading = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
    loading.setIndeterminate(true);
    loading.setVisibility(View.INVISIBLE);
    a.add(a.root, loading, 3);
    LinearLayout pager = a.add(a.root, a.box(true), 46);
    a.pad(pager, 8, 0);
    link(pager, "上一页", () -> go(index - 1));
    pageLabel = link(pager, "", this::jump);
    link(pager, "下一页", () -> go(index + 1));
    zoom = link(pager, "看细节", this::toggleZoom);
    link(
        pager,
        "换一版",
        () -> {
          ink.seed = new Random().nextLong();
          refresh(false);
        });
    LinearLayout panel = a.add(a.root, a.box(false), WRAP);
    a.pad(panel, 14, 9);
    panel.setBackgroundColor(WHITE);
    LinearLayout row = null;
    for (int k = 0; k < styles.length; k++) {
      if (k % 3 == 0) {
        if (k > 0) a.gap(panel, 7);
        row = a.add(panel, a.box(true), 44);
      } else a.gap(row, 7);
      final int style = k;
      TextView t = styles[k] = a.add(row, a.label(STYLES[k], 20, INK, false), 0, MATCH, 1);
      t.setGravity(Gravity.CENTER);
      t.setTypeface(ink.face(k));
      a.one(t);
      a.click(
          t,
          () -> {
            if (ink.style != style) {
              ink.style = style;
              refresh(false);
            }
          });
    }
    a.gap(panel, 9);
    LinearLayout bar = a.add(panel, a.box(true), 58);
    for (int i = 0; i < 4; i++) {
      if (i != 0) a.gap(bar, 6);
      final int which = i;
      LinearLayout slot = a.add(bar, a.box(false), 0, MATCH, 1);
      a.round(slot, PAPER, 12);
      slot.setGravity(Gravity.CENTER);
      TextView caption =
          a.add(slot, a.label(new String[] {"纸张", "墨色", "字号", "笔迹"}[i], 12, GRAY, false), 20);
      caption.setGravity(Gravity.CENTER);
      TextView t = options[i] = a.add(slot, a.label("", 14, INK, true), 24);
      t.setGravity(Gravity.CENTER);
      a.one(t);
      a.click(slot, () -> choose(which));
    }
    TextView note = a.add(panel, a.label("双指缩放查看笔迹  ·  仅转换文字，原件保留", 12, GRAY, false), 30);
    note.setGravity(Gravity.CENTER);
    a.one(note);
    labels();
  }

  void toggleZoom() {
    Board b = a.board;
    if (b.zoom > 1) {
      b.zoom = 1;
      b.dx = b.dy = 0;
      zoom.setText("看细节");
    } else {
      b.zoom = 3.2f;
      b.dx = b.dy = 100000;
      zoom.setText("看全页");
    }
    b.invalidate();
  }

  private void labels() {
    pageLabel.setText((index + 1) + " / " + pages.size());
    for (int i = 0; i < styles.length; i++) {
      boolean active = i == ink.style;
      a.round(styles[i], active ? GREEN : 0xfff1f5f3, 11);
      styles[i].setTextColor(active ? WHITE : INK);
      styles[i].setSelected(active);
    }
    options[0].setText(ink.located ? "原行位置" : PAPERS[ink.paper]);
    options[1].setText(COLORS[ink.color]);
    options[1].setTextColor(RGB[ink.color]);
    options[2].setText(SIZES[ink.size]);
    options[3].setText(MOOD[ink.mood]);
  }

  private void choose(int n) {
    if (n == 0) {
      String[] items = PAPERS;
      if (ink.canLocate(sources)) {
        items = Arrays.copyOf(PAPERS, 4);
        items[3] = "按原行位置  ·  白纸";
      }
      a.choose(
          "纸张与排版",
          items,
          i -> {
            ink.located = i == 3;
            ink.paper = i == 3 ? 0 : i;
            refresh(true);
          });
    }
    if (n == 1)
      a.choose(
          "墨色",
          COLORS,
          i -> {
            ink.color = i;
            refresh(false);
          });
    if (n == 2)
      a.choose(
          "字号",
          SIZES,
          i -> {
            ink.size = i;
            refresh(true);
          });
    if (n == 3)
      a.choose(
          "笔迹变化",
          MOOD,
          i -> {
            ink.mood = i;
            refresh(false);
          });
  }

  private void edit() {
    int src = pages.get(index).source;
    Source s = sources.get(src);
    editor(
        a,
        sources.size() > 1 ? "校对原文 · 第 " + (src + 1) + " 页" : "校对原文",
        s.text,
        text -> {
          s.replace(text);
          if (ink.located && !ink.canLocate(sources)) {
            ink.located = false;
            a.toast("行数已改变，已切换为自动排版");
          }
          refresh(true);
        });
  }

  private void go(int i) {
    if (i < 0 || i >= pages.size() || index == i) return;
    index = i;
    refresh(false);
  }

  private void jump() {
    if (pages.size() < 2) return;
    String[] menu = new String[pages.size()];
    for (int i = 0; i < pages.size(); i++) menu[i] = "第 " + (i + 1) + " 页";
    a.choose("跳到指定页", menu, this::go);
  }

  // Recompute in the same serial queue as OCR. Never allow saving a stale preview.
  void refresh(boolean reflow) {
    if (a.busy) return;
    a.busy = true;
    loading.setVisibility(View.VISIBLE);
    save.setAlpha(.5f);
    labels();
    int source = pages.get(index).source;
    int offset = index;
    while (offset > 0 && pages.get(offset - 1).source == source) offset--;
    final int relative = index - offset;
    a.jobs.execute(
        () -> {
          try {
            ArrayList<Sheet> next = reflow ? ink.plan(sources) : pages;
            int p = index;
            if (reflow) {
              p = 0;
              while (p + 1 < next.size() && next.get(p).source < source) p++;
              for (int j = 0;
                  j < relative && p + 1 < next.size() && next.get(p + 1).source == source;
                  j++) p++;
            }
            final int at = p;
            Bitmap image = ink.render(next.get(at), at);
            a.runOnUiThread(
                () -> {
                  a.busy = false;
                  if (a.isDestroyed() || a.isFinishing() || !"ink".equals(a.screen)) {
                    image.recycle();
                    return;
                  }
                  pages = next;
                  index = at;
                  preview = image;
                  a.board.image = image;
                  a.board.invalidate();
                  loading.setVisibility(View.INVISIBLE);
                  save.setAlpha(1);
                  save.setEnabled(true);
                  labels();
                });
          } catch (Exception | OutOfMemoryError ex) {
            a.runOnUiThread(
                () -> {
                  a.busy = false;
                  if (a.isDestroyed()) return;
                  loading.setVisibility(View.INVISIBLE);
                  save.setEnabled(false);
                  a.info("排版失败", ex instanceof IOException ? ex.getMessage() : "请减小字号或缩短内容后重试");
                });
          }
        });
  }

  Library.Doc write() throws Exception {
    Library.Doc copy = new Library.Doc();
    copy.title =
        "手写 · "
            + (a.doc == null
                ? Library.date(System.currentTimeMillis(), "MM月dd日 HH:mm")
                : a.doc.title);
    if (a.doc != null) copy.folder = a.doc.folder;
    try {
      for (int i = 0; i < pages.size(); i++) {
        final int num = i + 1;
        a.runOnUiThread(
            () -> {
              if (a.status != null) a.status.setText("保存手写副本  " + num + " / " + pages.size());
            });
        Sheet sh = pages.get(i);
        Bitmap b = i == index ? preview : ink.render(sh, i);
        try {
          Library.Page p = new Library.Page(a.lib.store(copy, b));
          sh.attach(p);
          copy.pages.add(p);
        } finally {
          if (b != preview) b.recycle();
        }
      }
      a.lib.save(copy);
      return copy;
    } catch (Exception | OutOfMemoryError e) {
      a.lib.delete(copy);
      throw e;
    }
  }

  private void save() {
    final Library.Doc[] result = new Library.Doc[1];
    a.work(
        "保存手写副本",
        () -> result[0] = write(),
        () -> {
          a.doc = result[0];
          a.index = index;
          a.detail();
          a.toast("已生成手写副本，可点右上角「导出」");
        });
  }
}
