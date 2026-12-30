package io.qingye.scan;

import android.content.Context;
import android.graphics.Bitmap;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission;
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import com.tom_roush.pdfbox.rendering.ImageType;
import com.tom_roush.pdfbox.rendering.PDFRenderer;
import java.io.File;
import java.io.IOException;

final class PdfTools {
  static PDDocument open(Context c, File f) throws IOException {
    PDFBoxResourceLoader.init(c);
    MemoryUsageSetting limits =
        MemoryUsageSetting.setupMixed(12L * 1024 * 1024).setTempDir(c.getCacheDir());
    return PDDocument.load(f, limits);
  }

  // Secondary renderer for unencrypted documents rejected by the system renderer.
  static void readPages(Library lib, Library.Doc doc, File f) throws Exception {
    try (PDDocument source = open(lib.ctx, f)) {
      if (source.isEncrypted()) throw new IOException("请先在原应用中打开并另存无密码版本");
      if (source.getNumberOfPages() == 0) throw new IOException("此 PDF 没有可读页面");
      PDFRenderer renderer = new PDFRenderer(source);
      renderer.setSubsamplingAllowed(true);
      for (int i = 0; i < source.getNumberOfPages(); i++) {
        PDRectangle box = source.getPage(i).getCropBox();
        float edge = Math.max(box.getWidth(), box.getHeight());
        if (!(edge > 0) || Float.isInfinite(edge)) throw new IOException("无效的 PDF 尺寸");
        Bitmap image = renderer.renderImage(i, Math.min(3f, Library.MAX / edge), ImageType.RGB);
        lib.append(doc, image, false);
      }
    }
  }

  static void protect(Context ctx, File in, File out, String password) throws Exception {
    try (PDDocument pdf = open(ctx, in)) {
      StandardProtectionPolicy policy =
          new StandardProtectionPolicy(password, password, new AccessPermission());
      policy.setEncryptionKeyLength(256);
      policy.setPreferAES(true);
      pdf.protect(policy);
      pdf.save(out);
    }
  }
}
