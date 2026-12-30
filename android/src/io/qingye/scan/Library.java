package io.qingye.scan;

import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

final class Library {
  // Allow two full ARGB buffers for resampling, with headroom for the VM,
  // OCR and the rest of the UI. Low-memory devices keep smaller originals.
  static final long HEAP_MB = Runtime.getRuntime().maxMemory() / (1024 * 1024);
  static final int MAX =
      HEAP_MB >= 256 ? 4200 : HEAP_MB >= 192 ? 3552 : HEAP_MB >= 128 ? 2992 : 2240;
  final Context ctx;
  final File root;

  Library(Context c) {
    ctx = c;
    root = new File(c.getFilesDir(), "pages");
    root.mkdirs();
  }

  static String uid() {
    return UUID.randomUUID().toString();
  }

  static String date(long t, String fmt) {
    return new SimpleDateFormat(fmt, Locale.CHINA).format(new Date(t));
  }

  static class Page {
    String id, raw, view, text = "";
    ArrayList<Reader.Line> lines = new ArrayList<>();

    Page(String name) {
      id = uid();
      raw = view = name;
    }

    Page(JSONObject obj) throws Exception {
      id = obj.getString("id");
      raw = obj.getString("raw");
      view = obj.getString("view");
      text = obj.optString("text");
      JSONArray data = obj.getJSONArray("lines");
      for (int i = 0; i < data.length(); i++) {
        JSONArray row = data.getJSONArray(i);
        lines.add(
            new Reader.Line(
                (float) row.getDouble(0),
                (float) row.getDouble(1),
                (float) row.getDouble(2),
                (float) row.getDouble(3),
                row.getString(4)));
      }
    }

    JSONObject json() throws Exception {
      JSONArray data = new JSONArray();
      for (Reader.Line l : lines)
        data.put(new JSONArray().put(l.x).put(l.y).put(l.w).put(l.h).put(l.text));
      return new JSONObject()
          .put("id", id)
          .put("raw", raw)
          .put("view", view)
          .put("text", text)
          .put("lines", data);
    }

    void setText(String s) {
      String[] rows = s.split("\n", -1);
      lines.clear();
      text = s;
      for (int i = 0; i < rows.length; i++)
        lines.add(
            new Reader.Line(
                .04f,
                .04f + i * .92f / rows.length,
                .92f,
                Math.min(.04f, .92f / rows.length),
                rows[i]));
    }
  }

  static class Doc {
    String id = uid(),
        title = "扫描 " + date(System.currentTimeMillis(), "MM月dd日 HH:mm"),
        folder = "";
    boolean star;
    long time = System.currentTimeMillis();
    ArrayList<Page> pages = new ArrayList<>();

    Doc() {}

    Doc(JSONObject j) throws Exception {
      id = j.getString("id");
      title = j.getString("title");
      star = j.getBoolean("star");
      time = j.getLong("time");
      folder = j.optString("folder");
      JSONArray a = j.getJSONArray("pages");
      for (int i = 0; i < a.length(); i++) pages.add(new Page(a.getJSONObject(i)));
    }

    JSONObject json() throws Exception {
      JSONArray a = new JSONArray();
      for (Page p : pages) a.put(p.json());
      return new JSONObject()
          .put("id", id)
          .put("title", title)
          .put("star", star)
          .put("folder", folder)
          .put("time", time)
          .put("pages", a);
    }

    boolean matches(String s) {
      if ((title + " " + folder).toLowerCase(Locale.ROOT).contains(s)) return true;
      for (Page p : pages) if (p.text.toLowerCase(Locale.ROOT).contains(s)) return true;
      return false;
    }
  }

  ArrayList<Doc> load() {
    ArrayList<Doc> docs = new ArrayList<>();
    File[] entries = root.listFiles();
    if (entries != null)
      for (File dir : entries)
        if (dir.isDirectory()) {
          try {
            byte[] bytes = java.nio.file.Files.readAllBytes(new File(dir, "data.json").toPath());
            Doc d = new Doc(new JSONObject(new String(bytes, "UTF-8")));
            if (!d.pages.isEmpty()) docs.add(d);
          } catch (Exception ignored) {
          }
        }
    docs.sort((a, b) -> Long.compare(b.time, a.time));
    return docs;
  }

  File dir(Doc d) {
    return new File(root, d.id);
  }

  File file(Doc d, String name) {
    return new File(dir(d), name);
  }

  void save(Doc d) throws Exception {
    d.time = System.currentTimeMillis();
    dir(d).mkdirs();
    File pending = file(d, "data.pending"), dst = file(d, "data.json");
    try {
      try (FileOutputStream out = new FileOutputStream(pending)) {
        out.write(d.json().toString().getBytes("UTF-8"));
        out.getFD().sync();
      }
      java.nio.file.Files.move(
          pending.toPath(),
          dst.toPath(),
          StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING);
    } finally {
      pending.delete();
    }
    HashSet<String> live = new HashSet<>();
    for (Page p : d.pages) {
      live.add(p.raw);
      live.add(p.view);
    }
    File[] all = dir(d).listFiles();
    if (all != null)
      for (File v : all)
        if (v.getName().endsWith(".jpg") && !live.contains(v.getName())) v.delete();
  }

  void delete(Doc d) {
    File[] files = dir(d).listFiles();
    if (files != null) for (File f : files) f.delete();
    dir(d).delete();
  }

  static Bitmap decode(File file, int max) throws IOException {
    BitmapFactory.Options opt = new BitmapFactory.Options();
    opt.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(file.getPath(), opt);
    int size = Math.max(opt.outWidth, opt.outHeight);
    opt.inSampleSize = 1;
    while (size / opt.inSampleSize >= max * 2L) opt.inSampleSize *= 2;
    opt.inJustDecodeBounds = false;
    opt.inPreferredConfig = Bitmap.Config.ARGB_8888;
    Bitmap b = BitmapFactory.decodeFile(file.getPath(), opt);
    if (b == null) throw new IOException("无法读取这张图片");
    int edge = Math.max(b.getWidth(), b.getHeight());
    if (edge > max) {
      Bitmap tmp =
          Bitmap.createScaledBitmap(
              b,
              Math.max(1, b.getWidth() * max / edge),
              Math.max(1, b.getHeight() * max / edge),
              true);
      if (tmp != b) b.recycle();
      b = tmp;
    }
    return b;
  }

  static int[] pixels(Bitmap b) {
    int w = b.getWidth(), h = b.getHeight();
    int[] data = new int[w * h];
    b.getPixels(data, 0, w, 0, 0, w, h);
    return data;
  }

  static Bitmap orient(Bitmap src, File f) {
    try {
      ExifInterface e = new ExifInterface(f.getPath());
      int o = e.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
      Matrix m = new Matrix();
      switch (o) {
        case 2:
          m.setScale(-1, 1);
          break;
        case 3:
          m.setRotate(180);
          break;
        case 4:
          m.setScale(1, -1);
          break;
        case 5:
          m.setRotate(90);
          m.postScale(-1, 1);
          break;
        case 6:
          m.setRotate(90);
          break;
        case 7:
          m.setRotate(-90);
          m.postScale(-1, 1);
          break;
        case 8:
          m.setRotate(-90);
          break;
        default:
          return src;
      }
      Bitmap res = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
      if (res != src) src.recycle();
      return res;
    } catch (Exception e) {
      return src;
    }
  }

  static void jpg(Bitmap b, File dst, int quality) throws IOException {
    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(dst))) {
      if (!b.compress(Bitmap.CompressFormat.JPEG, quality, out))
        throw new IOException("图片写入失败，请检查存储空间");
    }
  }

  String store(Doc d, Bitmap b) throws IOException {
    dir(d).mkdirs();
    String name = uid() + ".jpg";
    jpg(b, file(d, name), 96);
    return name;
  }

  static Bitmap fix(Bitmap b, float[] q, int mode) {
    int w = b.getWidth(), h = b.getHeight();
    return fix(pixels(b), w, h, q, mode);
  }

  private static Bitmap fix(int[] data, int w, int h, float[] q, int mode) {
    if (q == null) q = Vision.detect(data, w, h);
    if (!Arrays.equals(q, Vision.full())) {
      int a = Math.max(1, (int) Math.max(Vision.side(q, 0, 2, w, h), Vision.side(q, 6, 4, w, h)));
      int z = Math.max(1, (int) Math.max(Vision.side(q, 0, 6, w, h), Vision.side(q, 2, 4, w, h)));
      double scale = Math.min(1.0, (double) Math.max(w, h) / Math.max(a, z));
      a = Math.max(1, (int) (a * scale));
      z = Math.max(1, (int) (z * scale));
      data = Vision.warp(data, w, h, q, a, z);
      w = a;
      h = z;
    }
    Vision.filter(data, w, h, mode);
    return Bitmap.createBitmap(data, w, h, Bitmap.Config.ARGB_8888);
  }

  void append(Doc d, Bitmap b, boolean smart) throws Exception {
    append(d, b, smart, true);
  }

  private void append(Doc d, Bitmap b, boolean smart, boolean flatten) throws Exception {
    try {
      Page p = new Page(store(d, b));
      if (smart) {
        Bitmap v = flatten ? autoPage(b) : fix(b, null, 1);
        try {
          p.view = store(d, v);
        } finally {
          v.recycle();
        }
      }
      d.pages.add(p);
    } finally {
      if (!b.isRecycled()) b.recycle();
    }
  }

  // Own the bitmap until it has been transformed, including the fallback path.
  Bitmap autoPage(Bitmap b) {
    try {
      int w = b.getWidth(), h = b.getHeight();
      int[] data = pixels(b);
      b.recycle();
      if (DocumentTone.photograph(data, w, h)) {
        float[] grid = null;
        try (PageGrid model = new PageGrid(asset("page-grid.onnx").getPath())) {
          grid = model.predict(data, w, h);
        } catch (Exception | LinkageError ex) {
          android.util.Log.w(
              "Qingye", "Page correction unavailable, using perspective correction", ex);
        }
        ScanPage page = ScanPage.flatten(data, w, h, grid, MAX);
        if (page != null) {
          return Bitmap.createBitmap(page.pixels, page.w, page.h, Bitmap.Config.ARGB_8888);
        }
      }
      return fix(data, w, h, null, 1);
    } finally {
      if (!b.isRecycled()) b.recycle();
    }
  }

  Doc rescan(Doc source, List<Page> pages) throws Exception {
    Doc copy = new Doc();
    copy.title = source.title + " · 高清重扫";
    copy.folder = source.folder;
    try {
      for (Page original : pages) {
        File raw = file(source, original.raw);
        Bitmap fixed = autoPage(decode(raw, MAX));
        try {
          String path = uid() + ".jpg";
          dir(copy).mkdirs();
          java.nio.file.Files.copy(raw.toPath(), file(copy, path).toPath());
          Page page = new Page(path);
          page.view = store(copy, fixed);
          copy.pages.add(page);
        } finally {
          fixed.recycle();
        }
      }
      save(copy);
      return copy;
    } catch (Exception | OutOfMemoryError failure) {
      delete(copy);
      throw failure;
    }
  }

  void change(Doc d, Page p, Bitmap b) throws Exception {
    p.view = store(d, b);
    p.lines.clear();
    p.text = "";
    save(d);
  }

  void readFile(Doc d, File f, boolean pdf, boolean smart) throws Exception {
    readFile(d, f, pdf, smart, true);
  }

  void readFile(Doc d, File f, boolean pdf, boolean smart, boolean flatten) throws Exception {
    if (pdf) {
      int before = d.pages.size();
      try (ParcelFileDescriptor fd =
              ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
          PdfRenderer renderer = new PdfRenderer(fd)) {
        for (int i = 0; i < renderer.getPageCount(); i++)
          try (PdfRenderer.Page p = renderer.openPage(i)) {
            float s = Math.min(3f, (float) MAX / Math.max(p.getWidth(), p.getHeight()));
            Bitmap b =
                Bitmap.createBitmap(
                    Math.max(1, Math.round(p.getWidth() * s)),
                    Math.max(1, Math.round(p.getHeight() * s)),
                    Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.WHITE);
            p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
            append(d, b, false);
          }
      } catch (IOException | IllegalArgumentException | LinkageError e) {
        // Some runtimes lack the native PDF renderer. Retry only before any page is committed.
        if (d.pages.size() > before) throw e;
      }
      if (d.pages.size() == before) PdfTools.readPages(this, d, f);
    } else {
      Bitmap b = orient(decode(f, MAX), f);
      if (b.hasAlpha()) {
        Bitmap white = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        white.eraseColor(Color.WHITE);
        new Canvas(white).drawBitmap(b, 0, 0, null);
        b.recycle();
        b = white;
      }
      append(d, b, smart, flatten);
    }
  }

  void readUri(Doc d, Uri u, boolean smart, boolean flatten) throws Exception {
    File tmp = File.createTempFile("import", "tmp", ctx.getCacheDir());
    try {
      try (InputStream in = ctx.getContentResolver().openInputStream(u);
          OutputStream out = new FileOutputStream(tmp)) {
        if (in == null) throw new IOException("没有文件读取权限");
        Exports.transfer(in, out);
      }
      boolean pdf = "application/pdf".equals(ctx.getContentResolver().getType(u));
      try (InputStream in = new FileInputStream(tmp)) {
        byte[] sig = new byte[4];
        if (in.read(sig) == 4 && new String(sig, "US-ASCII").equals("%PDF")) pdf = true;
      }
      readFile(d, tmp, pdf, smart, flatten);
    } finally {
      tmp.delete();
    }
  }

  void duplicate(Doc from, Doc to, Page source) throws Exception {
    Page p = new Page(source.json());
    p.id = uid();
    String name = uid() + ".jpg";
    dir(to).mkdirs();
    try (OutputStream out = new FileOutputStream(file(to, name))) {
      Exports.copy(file(from, p.view), out);
    }
    p.raw = p.view = name;
    to.pages.add(p);
  }

  File asset(String name) throws Exception {
    File dst = new File(ctx.getFilesDir(), "v1-" + name);
    if (name.equals("chars.txt")) dst = new File(ctx.getFilesDir(), name);
    if (!dst.exists()) {
      File tmp = File.createTempFile("model", "tmp", ctx.getFilesDir());
      try (InputStream in = ctx.getAssets().open(name);
          OutputStream out = new FileOutputStream(tmp)) {
        Exports.transfer(in, out);
      }
      if (!tmp.renameTo(dst)) throw new IOException("无法加载识别模型");
    }
    return dst;
  }

  void ocr(Doc d, List<Page> pages, boolean skip) throws Exception {
    ocr(d, pages, skip, true);
  }

  void ocr(Doc d, List<Page> pages, boolean skip, boolean persist) throws Exception {
    if (skip) {
      boolean all = true;
      for (Page p : pages) if (p.text.isEmpty()) all = false;
      if (all) return;
    }
    asset("chars.txt");
    try (Reader reader =
        new Reader(
            asset("ch_PP-OCRv4_det_infer.onnx").getPath(),
            asset("ch_PP-OCRv4_rec_infer.onnx").getPath())) {
      for (Page p : pages) {
        if (skip && !p.text.isEmpty()) continue;
        Bitmap b = decode(file(d, p.view), Math.min(MAX, 3200));
        List<Reader.Line> lines = reader.read(pixels(b), b.getWidth(), b.getHeight());
        b.recycle();
        p.lines = new ArrayList<>(lines);
        p.text = Reader.asText(lines);
        if (persist) save(d);
      }
    }
  }

  Bitmap collage(Doc d, List<Page> pages, boolean card) throws Exception {
    int w = card ? 1654 : 1440, h = card ? 2339 : 0;
    ArrayList<Float> ratios = new ArrayList<>();
    for (Page p : pages) {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeFile(file(d, p.view).getPath(), o);
      float r = (float) o.outHeight / o.outWidth;
      ratios.add(r);
      if (!card) h += Math.max(1, Math.round(w * r));
    }
    if (!card && h > 8500) {
      w = Math.max(1, (int) (w * 8500.0 / h));
      h = 0;
      for (float r : ratios) h += Math.max(1, Math.round(w * r));
    }
    Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    out.eraseColor(Color.WHITE);
    Canvas c = new Canvas(out);
    int y = 0, i = 0;
    Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    for (Page p : pages) {
      Bitmap b = decode(file(d, p.view), 1500);
      int destH = Math.max(1, Math.round(w * ratios.get(i)));
      Rect box = new Rect(0, y, w, y + destH);
      if (card) {
        int top = pages.size() == 1 ? 955 : 500 + i * 850;
        box = new Rect(490, top, 1164, top + 425);
        if (b.getHeight() > b.getWidth()) {
          Matrix m = new Matrix();
          m.postRotate(90);
          Bitmap tmp = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
          b.recycle();
          b = tmp;
        }
      }
      c.drawBitmap(b, null, box, paint);
      b.recycle();
      y += destH;
      i++;
    }
    return out;
  }
}
