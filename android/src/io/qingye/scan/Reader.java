package io.qingye.scan;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.FloatBuffer;
import java.util.*;

// PP-OCRv4 on CPU. All coordinates in the exported rows are relative to this page.
final class Reader implements AutoCloseable {
  static final class Line {
    float x, y, w, h;
    String text;

    Line(float x, float y, float w, float h, String text) {
      this.x = x;
      this.y = y;
      this.w = w;
      this.h = h;
      this.text = text;
    }
  }

  static final class Box {
    int x, y, r, b;

    Box(int x, int y, int r, int b) {
      this.x = x;
      this.y = y;
      this.r = r;
      this.b = b;
    }

    int height() {
      return b - y;
    }
  }

  final OrtEnvironment env = OrtEnvironment.getEnvironment();
  final OrtSession det, rec;
  final String[] words;

  Reader(String d, String r) throws Exception {
    try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
      opts.setIntraOpNumThreads(2);
      opts.setInterOpNumThreads(1);
      opts.setMemoryPatternOptimization(false);
      det = env.createSession(d, opts);
      rec = env.createSession(r, opts);
      List<String> dict = new ArrayList<>();
      try (BufferedReader br =
          new BufferedReader(
              new InputStreamReader(
                  new FileInputStream(new File(new File(r).getParentFile(), "chars.txt")),
                  "UTF-8"))) {
        String s;
        while ((s = br.readLine()) != null) dict.add(s);
      }
      words = dict.toArray(new String[0]);
    }
  }

  public void close() throws OrtException {
    det.close();
    rec.close();
  }

  float[] infer(
      OrtSession net, int[] img, int w, int h, int l, int t, int r, int b, int ow, int oh, int pad)
      throws Exception {
    int size = oh * pad;
    float[] data = new float[3 * size];
    for (int y = 0; y < oh; y++) {
      float yy = Math.max(t, Math.min(b - 1, t + (y + .5f) * (b - t) / oh - .5f));
      for (int x = 0; x < ow; x++) {
        float xx = Math.max(l, Math.min(r - 1, l + (x + .5f) * (r - l) / ow - .5f));
        int c = PageGrid.sample(img, w, h, xx, yy), i = y * pad + x;
        data[i] = (c & 255) / 127.5f - 1;
        data[size + i] = (c >> 8 & 255) / 127.5f - 1;
        data[2 * size + i] = (c >> 16 & 255) / 127.5f - 1;
      }
    }
    try (OnnxTensor input =
            OnnxTensor.createTensor(env, FloatBuffer.wrap(data), new long[] {1, 3, oh, pad});
        OrtSession.Result out =
            net.run(Collections.singletonMap(net.getInputNames().iterator().next(), input))) {
      FloatBuffer fb = ((OnnxTensor) out.get(0)).getFloatBuffer();
      float[] v = new float[fb.remaining()];
      fb.get(v);
      return v;
    }
  }

  String readLine(int[] p, int w, int h, Box z) throws Exception {
    int dest = Math.min(1600, Math.max(8, (int) Math.ceil((z.r - z.x) * 48.0 / z.height())));
    float[] scores =
        infer(rec, p, w, h, z.x, z.y, z.r, z.b, dest, 48, Math.max(320, (dest + 7) / 8 * 8));
    int vocab = words.length + 2, prev = -1, n = 0;
    float conf = 0;
    if (scores.length % vocab != 0) throw new IOException("字典与模型不一致");
    StringBuilder s = new StringBuilder();
    for (int i = 0; i < scores.length; i += vocab) {
      int arg = 0;
      for (int j = 1; j < vocab; j++) if (scores[i + j] > scores[i + arg]) arg = j;
      if (arg != prev && arg > 0) {
        s.append(arg == vocab - 1 ? " " : words[arg - 1]);
        conf += scores[i + arg];
        n++;
      }
      prev = arg;
    }
    return conf >= n * .47 ? s.toString().trim() : "";
  }

  List<Line> read(int[] p, int w, int h) throws Exception {
    int longest = Math.max(w, h);
    boolean highRes = longest >= 1400 && Runtime.getRuntime().maxMemory() >= 192L * 1024 * 1024;
    float scale = Math.min(2f, (highRes ? 1504f : 1152f) / longest);
    int dw = Math.max(32, Math.round(w * scale / 32) * 32),
        dh = Math.max(32, Math.round(h * scale / 32) * 32);
    float[] m = infer(det, p, w, h, 0, 0, w, h, dw, dh, dw);
    int[] queue = new int[dw * dh];
    ArrayList<Box> boxes = new ArrayList<>();
    for (int i = 0; i < m.length; i++) {
      if (m[i] < .29f) continue;
      queue[0] = i;
      float sum = m[i];
      m[i] = 0;
      int end = 1, l = dw, r = 0, t = dh, b = 0;
      for (int j = 0; j < end; j++) {
        int idx = queue[j], x = idx % dw, y = idx / dw;
        l = Math.min(x, l);
        r = Math.max(x, r);
        t = Math.min(y, t);
        b = Math.max(y, b);
        for (int v = Math.max(y - 1, 0); v <= Math.min(y + 1, dh - 1); v++) {
          for (int u = Math.max(x - 1, 0); u <= Math.min(x + 1, dw - 1); u++) {
            int k = v * dw + u;
            if (m[k] >= .29f) {
              sum += m[k];
              queue[end++] = k;
              m[k] = 0;
            }
          }
        }
      }
      if (end < 10 || sum / end < .49 || r - l < 3 || b - t < 2) continue;
      int extra = Math.max(2, Math.round((b - t + 1) * (r - l + 1) * .77f / (b - t + r - l + 2)));
      boxes.add(
          new Box(
              Math.max(0, (l - extra) * w / dw),
              Math.max(0, (t - extra) * h / dh),
              Math.min(w, (r + extra + 1) * w / dw),
              Math.min(h, (b + extra + 1) * h / dh)));
    }
    boxes.sort(Comparator.comparingInt(a -> a.y + a.b));
    List<Line> lines = new ArrayList<>();
    for (int i = 0; i < boxes.size(); ) {
      int j = i + 1;
      Box first = boxes.get(i);
      while (j < boxes.size()) {
        Box z = boxes.get(j);
        if (z.y + z.b - first.y - first.b > Math.min(first.height(), z.height()) * .84) break;
        j++;
      }
      boxes.subList(i, j).sort(Comparator.comparingInt(z -> z.x));
      for (int k = i; k < j; k++) {
        Box z = boxes.get(k);
        if (z.height() < 2 || z.r <= z.x) continue;
        String s = readLine(p, w, h, z);
        if (!s.isEmpty())
          lines.add(
              new Line(
                  (float) z.x / w,
                  (float) z.y / h,
                  (float) (z.r - z.x) / w,
                  (float) z.height() / h,
                  s));
      }
      i = j;
    }
    if (lines.isEmpty() && w > h * 1.5) {
      String s = readLine(p, w, h, new Box(0, 0, w, h));
      if (!s.isEmpty()) lines.add(new Line(0, 0, 1, 1, s));
    }
    return lines;
  }

  static String asText(List<Line> lines) {
    StringBuilder out = new StringBuilder();
    Line prev = null;
    for (Line l : lines) {
      if (prev != null)
        out.append(
            Math.abs(prev.y + prev.h / 2 - l.y - l.h / 2) < .44 * Math.min(l.h, prev.h)
                ? "\t"
                : "\n");
      out.append(l.text);
      prev = l;
    }
    return out.toString();
  }
}
