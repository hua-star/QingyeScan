package io.qingye.scan;

import static io.qingye.scan.Library.*;

import android.graphics.BitmapFactory;
import java.io.*;
import java.util.*;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.io.outputstream.ZipOutputStream;
import net.lingala.zip4j.model.*;
import net.lingala.zip4j.model.enums.*;
import org.json.*;

final class Backup {
  private static void begin(ZipOutputStream stream, String name) throws Exception {
    ZipParameters item = new ZipParameters();
    item.setFileNameInZip(name);
    item.setEncryptFiles(true);
    item.setEncryptionMethod(EncryptionMethod.AES);
    item.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);
    item.setCompressionLevel(CompressionLevel.FASTEST);
    stream.putNextEntry(item);
  }

  static void write(Library lib, Doc d, File dst, char[] password) throws Exception {
    try (ZipOutputStream out =
        new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(dst)), password)) {
      begin(out, "qingye-v1.json");
      out.write(d.json().toString().getBytes("UTF-8"));
      out.closeEntry();
      int i = 0;
      for (Page page : d.pages) {
        String base = String.format(Locale.ROOT, "page-%05d", ++i);
        begin(out, base + ".jpg");
        Exports.copy(lib.file(d, page.view), out);
        out.closeEntry();
        if (!page.raw.equals(page.view)) {
          begin(out, base + "-original.jpg");
          Exports.copy(lib.file(d, page.raw), out);
          out.closeEntry();
        }
      }
    } catch (Exception e) {
      dst.delete();
      throw e;
    } finally {
      Arrays.fill(password, '\0');
    }
  }

  private static void entry(ZipFile archive, String name, OutputStream out, long max)
      throws Exception {
    FileHeader h = archive.getFileHeader(name);
    if (h == null
        || !h.isEncrypted()
        || h.getEncryptionMethod() != EncryptionMethod.AES
        || h.getUncompressedSize() > max) throw new IOException("无效的备份内容");
    try (InputStream in = archive.getInputStream(h)) {
      byte[] block = new byte[32768];
      int n;
      long count = 0;
      while ((n = in.read(block)) != -1) {
        count += n;
        if (count > max) throw new IOException("备份条目过大");
        out.write(block, 0, n);
      }
      if (count != h.getUncompressedSize()) throw new IOException("备份不完整");
    }
  }

  private static String picture(Library lib, Doc doc, ZipFile archive, String name)
      throws Exception {
    String file = uid() + ".jpg";
    File dst = lib.file(doc, file);
    try (OutputStream out = new FileOutputStream(dst)) {
      entry(archive, name, out, 32L * 1024 * 1024);
    }
    BitmapFactory.Options opt = new BitmapFactory.Options();
    opt.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(dst.getPath(), opt);
    if (opt.outWidth < 1
        || opt.outHeight < 1
        || !"image/jpeg".equals(opt.outMimeType)
        || Math.max(opt.outHeight, opt.outWidth) > 9000) throw new IOException("无效的页面");
    return file;
  }

  static Doc read(Library lib, File src, char[] password) throws Exception {
    Doc fresh = new Doc();
    try (ZipFile z = new ZipFile(src, password)) {
      ByteArrayOutputStream buf = new ByteArrayOutputStream();
      entry(z, "qingye-v1.json", buf, 32L * 1024 * 1024);
      Doc source = new Doc(new JSONObject(buf.toString("UTF-8")));
      if (source.pages.isEmpty() || source.pages.size() > z.getFileHeaders().size() - 1)
        throw new IOException("页数无效");
      fresh.title = source.title;
      fresh.folder = source.folder;
      fresh.star = source.star;
      if (!lib.dir(fresh).mkdirs()) throw new IOException("存储不可用");
      int i = 0;
      for (Page page : source.pages) {
        String base = String.format(Locale.ROOT, "page-%05d", ++i);
        boolean same = page.view.equals(page.raw);
        page.view = picture(lib, fresh, z, base + ".jpg");
        page.raw = same ? page.view : picture(lib, fresh, z, base + "-original.jpg");
        page.id = uid();
        fresh.pages.add(page);
      }
      lib.save(fresh);
      return fresh;
    } catch (Exception e) {
      lib.delete(fresh);
      throw new IOException("请检查备份密码和文件完整性，并确保设备存储空间充足。", e);
    } finally {
      Arrays.fill(password, '\0');
    }
  }
}
