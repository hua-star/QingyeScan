package io.qingye.scan;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(
    sdk = {33, 35},
    manifest = Config.NONE,
    qualifiers = "zh-rCN-w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScanTest {
  void snap(Main a, String name) throws Exception {
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    int w = a.dp(393), h = a.dp(852);
    a.root.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    a.root.layout(0, 0, w, h);
    a.root.getViewTreeObserver().dispatchOnPreDraw();
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    a.root.draw(new Canvas(b));
    try (FileOutputStream o = new FileOutputStream("build/testing/" + name + ".png")) {
      b.compress(Bitmap.CompressFormat.PNG, 98, o);
    }
  }

  @Test
  @Config(sdk = 35)
  public void handwriting() throws Exception {
    org.robolectric.android.controller.ActivityController<Main> act =
        Robolectric.buildActivity(Main.class);
    Main a = act.get();
    a.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
    act.setup();
    android.content.res.AssetManager.class
        .getMethod("addAssetPath", String.class)
        .invoke(a.getAssets(), new File("build/Qingye.apk").getAbsolutePath());
    a.smart = false;
    int initial = a.lib.load().size();
    InkInput in = new InkInput(a);
    try {
      in.file(new File("test.docx"));
      assertEquals(2, in.sources.size());
      assertTrue(in.sources.get(0).text.contains("文字识别"));
      in.file(new File("test.pdf"));
      assertEquals(4, in.sources.size());
      assertTrue(in.sources.get(3).text.contains("365"));
      assertTrue(in.sources.get(2).located());
      in.file(new File("sample.jpg"));
      in.finish();
      assertEquals(5, in.sources.size());
      assertTrue(in.sources.get(4).text.contains("2026"));
      assertTrue(in.sources.get(4).located());
    } finally {
      in.close();
    }
    assertEquals(initial, a.lib.load().size());

    String demo =
        "河边的早晨\n"
            + "　　清晨，我沿着小河慢慢地走。柳树的枝条垂到水面上，风一吹，河里就多了许多细细的波纹。\n"
            + "　　桥那边传来自行车的铃声。卖早点的小车刚刚停好，白色的热气从竹笼里冒出来，一团一团，散在晨光里。\n"
            + "　　小路的尽头有家花店。店主正给门口的花浇水，一只麻雀落在台阶上，歪着头看了我一眼，又蹦到树上去了。\n"
            + "　　我在长椅上坐了一会儿，拿出本子，写下今天想记住的几件小事。\n\n"
            + "　　风轻轻地吹，云慢慢地走。\n"
            + "　　一朵花，两只鸟，三五个赶路的人。\n"
            + "　　愿每一个平凡的早晨，都值得认真看一看。";
    InkStudio studio = new InkStudio(a, new ArrayList<>(Arrays.asList(new Ink.Source(demo))));
    studio.open(() -> {});
    a.jobs.submit(() -> {}).get();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals("ink", a.screen);
    Ink ink = studio.ink;
    assertEquals(1, studio.pages.size());
    ink.seed = 592672;
    studio.refresh(false);
    a.jobs.submit(() -> {}).get();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    snap(a, "ink");
    studio.toggleZoom();
    snap(a, "inkzoom");
    studio.toggleZoom();
    Bitmap check = ink.render(studio.pages.get(0), 0);
    assertTrue(check.sameAs(a.board.image));
    check.recycle();
    ink.seed++;
    check = ink.render(studio.pages.get(0), 0);
    assertFalse(check.sameAs(a.board.image));
    check.recycle();
    ink.seed--;
    Library.Doc copy = studio.write();
    Library.Page result = copy.pages.get(0);
    assertTrue(result.text.contains("河边的早晨"));
    assertTrue(result.lines.size() > 8);
    assertEquals(initial + 1, a.lib.load().size());
    a.doc = copy;
    InkInput stored = new InkInput(a);
    stored.existing(true);
    assertEquals(result.text, stored.sources.get(0).text);
    assertTrue(stored.sources.get(0).located());
    ink.located = true;
    assertEquals(result.lines.size(), ink.plan(stored.sources).get(0).rows.size());
    ink.located = false;
    String longText = String.join("", Collections.nCopies(160, "窗前的树在风里轻轻摇动，白云也在慢慢地走。"));
    for (int paper = 0; paper < 3; paper++) {
      ink.paper = paper;
      ArrayList<Ink.Sheet> flow = ink.plan(Arrays.asList(new Ink.Source(longText)));
      assertTrue(flow.size() > 3);
      StringBuilder joined = new StringBuilder();
      for (Ink.Sheet page : flow)
        for (Ink.Row row : page.rows) {
          assertTrue(row.base + row.em * .23f < Ink.H);
          assertTrue(row.x + row.step * Ink.units(row.text, page.grid > 0) < Ink.W);
          joined.append(row.text);
        }
      assertEquals(longText, joined.toString());
    }
    ink.paper = 1;
    saveExamples(a, ink, copy, result);
    a.lib.delete(copy);
    assertEquals(initial, a.lib.load().size());
    act.pause().stop().destroy();
  }

  void saveExamples(Main a, Ink ink, Library.Doc doc, Library.Page letter) throws Exception {
    Bitmap sheet = Bitmap.createBitmap(Ink.W, Ink.H, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(sheet);
    c.drawColor(0xfffaf9f4);
    Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    label.setColor(0xff13664f);
    label.setTextSize(34);
    c.drawText(
        "青页扫描     /     转手写                                      01     —     06", 116, 106, label);
    label.setTextSize(72);
    label.setColor(0xff143d33);
    c.drawText("六种中文笔迹", 110, 224, label);
    label.setColor(0xff556862);
    label.setTextSize(34);
    c.drawText("同一段文字，使用蓝黑墨色、中号、自然笔迹。第二页是清劲行楷的整页示例。", 114, 300, label);
    HashSet<Integer> hashes = new HashSet<>();
    for (int k = 0; k < 6; k++) {
      ink.style = k;
      Ink.Source src = new Ink.Source("山风轻轻，落叶慢慢，日子一天一天地过。2026年\n清晨的第一缕阳光，在窗台上画出一片金色。");
      Ink.Sheet page = ink.plan(Arrays.asList(src)).get(0);
      Bitmap b = ink.render(page, k);
      int y = 382 + 345 * k;
      label.setColor(0xff036448);
      label.setTextSize(40);
      c.drawText("0" + (k + 1) + "     " + Ink.STYLES[k], 118, y + 38, label);
      label.setColor(0xffd5dfd9);
      label.setStrokeWidth(2);
      c.drawLine(419, y + 25, 1688, y + 25, label);
      c.drawBitmap(b, new Rect(96, 107, 1704, 337), new Rect(96, y + 62, 1704, y + 292), null);
      int[] sample = new int[1440 * 190];
      b.getPixels(sample, 0, 1440, 115, 124, 1440, 190);
      int dark = 0;
      for (int pixel : sample) if (Color.green(pixel) < 120) dark++;
      assertTrue(dark > 6000);
      hashes.add(Arrays.hashCode(sample));
      b.recycle();
    }
    assertEquals(6, hashes.size());
    label.setColor(0xff556862);
    label.setTextSize(31);
    c.drawText("试试「换一版」，比较重复字的笔画、倾斜和间距。", 116, 2490, label);
    File cover = new File("build/testing/inkcover.jpg");
    Library.jpg(sheet, cover, 98);
    sheet.recycle();
    List<Exports.Page> pages =
        Arrays.asList(
            new Exports.Page(cover, Ink.W, Ink.H, "", new ArrayList<Reader.Line>()),
            new Exports.Page(
                a.lib.file(doc, letter.view), Ink.W, Ink.H, letter.text, letter.lines));
    Exports.write(new File("build/testing/handwriting.pdf"), pages, "pdf", true);
    Exports.write(new File("build/testing/handwriting.docx"), pages, "pageword", true);
    Exports.write(
        new File("build/testing/image-only.pdf"),
        Collections.singletonList(
            new Exports.Page(new File("sample.jpg"), 1100, 800, "", new ArrayList<Reader.Line>())),
        "pdf",
        true);
    InkInput scan = new InkInput(a);
    try {
      scan.file(new File("build/testing/image-only.pdf"));
      scan.finish();
      assertTrue(scan.sources.get(0).text.contains("2026"));
    } finally {
      scan.close();
    }
  }

  void waitJob(Main a) throws Exception {
    a.jobs.submit(() -> {}).get();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
  }

  void touch(LetterBoard b, int action, float x, float y) {
    MotionEvent e = MotionEvent.obtain(12L, 15L, action, x, y, 0);
    b.onTouchEvent(e);
    e.recycle();
  }

  @Test
  @Config(sdk = 35)
  public void photoText() throws Exception {
    org.robolectric.android.controller.ActivityController<Main> act =
        Robolectric.buildActivity(Main.class);
    Main a = act.get();
    a.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
    act.setup();
    android.content.res.AssetManager.class
        .getMethod("addAssetPath", String.class)
        .invoke(a.getAssets(), new File("build/Qingye.apk").getAbsolutePath());
    File source = new File("sample.jpg").getCanonicalFile();
    byte[] bytes = java.nio.file.Files.readAllBytes(source.toPath());
    PhotoEdit.pick(a);
    Intent picker = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
    assertEquals("image/*", picker.getType());
    a.onActivityResult(
        PhotoEdit.PICK, Activity.RESULT_OK, new Intent().setData(android.net.Uri.fromFile(source)));
    waitJob(a);
    assertEquals("photo", a.screen);
    snap(a, "photo");
    PhotoEdit p = a.photo;
    int w = p.image.getWidth(), h = p.image.getHeight();
    int[] original = Library.pixels(p.image);
    PhotoEdit.Target found = null;
    for (PhotoEdit.Target line : p.lines) if (line.text.contains("文字识别")) found = line;
    assertNotNull(found);
    RectF box = p.board.displayed(found.rect);
    touch(p.board, MotionEvent.ACTION_DOWN, box.centerX(), box.centerY());
    touch(p.board, MotionEvent.ACTION_UP, box.centerX(), box.centerY());
    waitJob(a);
    assertEquals("replace", a.screen);
    Rect target = p.match.patch.area;
    p.edit.setText(found.text.replace("识别", "编辑"));
    p.preview();
    snap(a, "replace");
    p.apply();
    assertEquals("photo", a.screen);
    int[] changed = Library.pixels(p.image);
    int changedPixels = 0;
    for (int i = 0; i < original.length; i++)
      if (original[i] != changed[i]) {
        assertTrue(target.contains(i % w, i / w));
        changedPixels++;
      }
    assertTrue(changedPixels > 100);
    p.png();
    waitJob(a);
    Intent output = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
    assertEquals("image/png", output.getType());
    Bitmap saved = BitmapFactory.decodeFile(new File(Files.dir(a), a.exportName).getPath());
    assertArrayEquals(changed, Library.pixels(saved));
    saved.recycle();
    a.onActivityResult(13, Activity.RESULT_CANCELED, null);
    p.undo();
    assertArrayEquals(original, Library.pixels(p.image));
    snap(a, "photo");
    p.toggle.performClick();
    assertTrue(p.board.manual);
    RectF bounds = p.board.displayed(PhotoEdit.padded(found));
    touch(p.board, MotionEvent.ACTION_DOWN, bounds.left, bounds.top);
    touch(p.board, MotionEvent.ACTION_MOVE, bounds.right, bounds.bottom);
    touch(p.board, MotionEvent.ACTION_UP, bounds.right, bounds.bottom);
    waitJob(a);
    assertEquals("replace", a.screen);
    p.edit.setText("中文");
    p.change(0, 94);
    p.change(2, 2);
    p.preview();
    p.apply();
    assertFalse(Arrays.equals(original, Library.pixels(p.image)));
    p.undo();
    assertArrayEquals(original, Library.pixels(p.image));
    assertArrayEquals(bytes, java.nio.file.Files.readAllBytes(source.toPath()));
    p.libraryCopy();
    waitJob(a);
    assertEquals("detail", a.screen);
    assertEquals(1, a.doc.pages.size());
    assertTrue(a.doc.pages.get(0).text.isEmpty());
    assertNull(a.photo);
    a.lib.delete(a.doc);
    act.pause().stop().destroy();
  }

  @Test
  public void cameraAndFiles() throws Exception {
    org.robolectric.android.controller.ActivityController<Main> act =
        Robolectric.buildActivity(Main.class);
    Main a = act.get();
    a.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
    act.setup();
    android.content.res.AssetManager.class
        .getMethod("addAssetPath", String.class)
        .invoke(a.getAssets(), new File("build/Qingye.apk").getAbsolutePath());
    a.camera("");
    Intent camera = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
    assertEquals(android.provider.MediaStore.ACTION_IMAGE_CAPTURE, camera.getAction());
    android.net.Uri u = camera.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT);
    Files files = Robolectric.setupContentProvider(Files.class, "io.qingye.scan.files");
    assertEquals("image/jpeg", files.getType(u));
    try (OutputStream stream =
        new ParcelFileDescriptor.AutoCloseOutputStream(files.openFile(u, "w"))) {
      Exports.copy(new File("sample.jpg"), stream);
    }
    a.onActivityResult(11, Activity.RESULT_OK, null);
    a.jobs.submit(() -> {}).get();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals("detail", a.screen);
    assertEquals(1, a.doc.pages.size());
    assertEquals(1, a.lib.load().size());
    a.produce("pdf", false, true, true, 0);
    a.jobs.submit(() -> {}).get();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    Intent save = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
    assertEquals(Intent.ACTION_CREATE_DOCUMENT, save.getAction());
    assertEquals("application/pdf", save.getType());
    File result = new File(Files.dir(a), a.exportName);
    assertTrue(result.length() > 2000);
    try (OutputStream out = new FileOutputStream("build/testing/out.pdf")) {
      Exports.copy(result, out);
    }
    a.lib.delete(a.doc);
    act.pause().stop().destroy();
  }

  @Test
  public void roundTrip() throws Exception {
    org.robolectric.android.controller.ActivityController<Main> act =
        Robolectric.buildActivity(Main.class);
    Main a = act.get();
    a.setTheme(android.R.style.Theme_Material_Light_NoActionBar);
    act.setup();
    android.content.res.AssetManager.class
        .getMethod("addAssetPath", String.class)
        .invoke(a.getAssets(), new File("build/Qingye.apk").getAbsolutePath());
    assertEquals("home", a.screen);
    snap(a, "home");
    Library lib = a.lib;
    Library.Doc d = new Library.Doc();
    d.title = "办公用品清单";
    lib.readFile(d, new File("sample.jpg"), false, true);
    lib.save(d);
    assertTrue(lib.file(d, d.pages.get(0).view).isFile());
    lib.duplicate(d, d, d.pages.get(0));
    lib.ocr(d, Collections.singletonList(d.pages.get(0)), false);
    System.out.println("OCR " + d.pages.get(0).text);
    assertTrue(d.pages.get(0).text.contains("2026"));
    assertTrue(d.pages.get(0).text.contains("钢笔"));
    d.folder = "公司";
    d.star = true;
    lib.save(d);
    a.home();
    assertEquals(1, a.docs.size());
    assertTrue(a.docs.get(0).matches("青页"));
    assertEquals(2, a.docs.get(0).pages.size());
    snap(a, "library");
    a.doc = a.docs.get(0);
    a.detail();
    snap(a, "detail");
    assertEquals("detail", a.screen);
    assertNotNull(a.board);
    a.pages();
    snap(a, "pages");
    a.edit("crop");
    assertTrue(Vision.valid(a.board.q));
    snap(a, "crop");
    a.edit("mark");
    assertEquals(1, a.board.tool);
    snap(a, "mark");
    a.textPage();
    snap(a, "ocr");
    a.detail();
    Bitmap card = lib.collage(d, d.pages, true);
    assertEquals(2339, card.getHeight());
    card.recycle();
    Bitmap longImg = lib.collage(d, d.pages, false);
    assertTrue(longImg.getHeight() > longImg.getWidth());
    longImg.recycle();
    Bitmap image = Library.decode(lib.file(d, d.pages.get(0).view), 2000);
    lib.change(d, d.pages.get(0), image);
    assertEquals("", d.pages.get(0).text);
    File archive = new File("build/testing/my-test.zip");
    Backup.write(lib, d, archive, "testBackup01".toCharArray());
    try {
      Backup.read(lib, archive, "not-the-password".toCharArray());
      fail("wrong password accepted");
    } catch (IOException expected) {
    }
    assertEquals(1, lib.load().size());
    Library.Doc restored = Backup.read(lib, archive, "testBackup01".toCharArray());
    assertEquals(2, restored.pages.size());
    assertEquals(d.title, restored.title);
    assertNotEquals(d.id, restored.id);
    assertTrue(lib.file(restored, restored.pages.get(0).view).isFile());
    lib.delete(restored);
    lib.delete(d);
    assertEquals(0, lib.load().size());
    Library.Doc portrait = new Library.Doc();
    lib.readFile(portrait, new File("build/testing/portrait.jpg"), false, true);
    lib.save(portrait);
    Library.Page before = portrait.pages.get(0);
    Bitmap corrected = Library.decode(lib.file(portrait, before.view), 2000);
    assertTrue("portrait model was skipped", corrected.getHeight() > 1024);
    corrected.recycle();
    Library.Doc copy = lib.rescan(portrait, portrait.pages);
    assertNotEquals(portrait.id, copy.id);
    assertEquals(1, copy.pages.size());
    assertEquals(2, lib.load().size());
    assertEquals(
        lib.file(portrait, before.raw).length(), lib.file(copy, copy.pages.get(0).raw).length());
    lib.delete(copy);
    assertTrue(lib.file(portrait, before.raw).isFile());
    lib.delete(portrait);
    Library.Doc pdf = new Library.Doc();
    lib.readFile(pdf, new File("test.pdf"), true, false);
    assertEquals(2, pdf.pages.size());
    Bitmap rendered = Library.decode(lib.file(pdf, pdf.pages.get(0).view), 1200);
    int count = 0;
    for (int px : Library.pixels(rendered)) if (Vision.gray(px) < 120) count++;
    assertTrue("PDF render produced empty image", count > 500);
    lib.delete(pdf);
    PdfTools.protect(
        a, new File("test.pdf"), new File("build/testing/protected.pdf"), "demo-password-2026");
    act.pause().stop().destroy();
  }
}
