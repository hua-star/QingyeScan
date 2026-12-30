package io.qingye.scan;

import ai.onnxruntime.*;
import java.nio.FloatBuffer;
import java.util.*;

/** UVDoc estimates geometry only. No document text or pixels are synthesized. */
final class PageGrid implements AutoCloseable {
  static final int W = 488, H = 712, N = 31, M = 45, L = N * M;
  final OrtEnvironment env = OrtEnvironment.getEnvironment();
  final OrtSession net;

  PageGrid(String path) throws OrtException {
    try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
      opts.setIntraOpNumThreads(2);
      opts.setInterOpNumThreads(1);
      opts.setMemoryPatternOptimization(false);
      opts.setCPUArenaAllocator(false);
      net = env.createSession(path, opts);
    }
  }

  public void close() throws OrtException {
    net.close();
  }

  float[] predict(int[] p, int w, int h) throws OrtException {
    float[] input = new float[W * H * 3];
    for (int y = 0; y < H; y++)
      for (int x = 0; x < W; x++) {
        int red = 0, green = 0, blue = 0;
        for (int j = 0; j < 3; j++) {
          int sy = (6 * y + 1 + 2 * j) * h / (H * 6);
          for (int k = 0; k < 3; k++) {
            int sx = (6 * x + 1 + 2 * k) * w / (W * 6);
            int c = p[sy * w + sx];
            red += c >> 16 & 255;
            green += c >> 8 & 255;
            blue += c & 255;
          }
        }
        int i = y * W + x;
        input[i] = red / 2295f;
        input[i + W * H] = green / 2295f;
        input[i + W * H * 2] = blue / 2295f;
      }
    float[] a = new float[2 * L];
    try (OnnxTensor t =
            OnnxTensor.createTensor(env, FloatBuffer.wrap(input), new long[] {1, 3, H, W});
        OrtSession.Result result = net.run(Collections.singletonMap("image", t))) {
      FloatBuffer grid = ((OnnxTensor) result.get(0)).getFloatBuffer();
      if (grid.remaining() != a.length) throw new IllegalStateException("校正模型输出尺寸异常");
      grid.get(a);
    }
    for (int i = 0; i < a.length; i++) a[i] = (a[i] + 1) * .5f;
    return a;
  }

  static float[] bounds(float[] a) {
    int r = N - 1, b = L - N;
    return new float[] {a[0], a[L], a[r], a[L + r], a[L - 1], a[L + L - 1], a[b], a[L + b]};
  }

  static boolean valid(float[] a) {
    if (a == null || a.length != 2 * L || !Vision.valid(bounds(a))) return false;
    for (int i = 0; i < 2 * L; i++)
      if (!Float.isFinite(a[i]) || a[i] < -.24f || a[i] > 1.24f) return false;
    double area = 0;
    for (int y = 0; y < M - 1; y++)
      for (int x = 0; x < N - 1; x++) {
        int i = y * N + x;
        float dx = (a[i + 1] - a[i]) * (N - 1), dy = (a[i + L + N] - a[i + L]) * (M - 1);
        float cross = (a[i + N] - a[i]) * (a[i + L + 1] - a[i + L]) * (N - 1) * (M - 1);
        if (dx < .15f || dy < .15f || dx * dy - cross < .055 || dx > 3.5 || dy > 3.5) return false;
        area += dx * dy - cross;
      }
    return area > (M - 1) * (N - 1) * .20;
  }

  static float at(float[] grid, float u, float v, int off) {
    float x = u * (N - 1), y = v * (M - 1);
    int ix = Math.max(0, Math.min(N - 2, (int) x)), iy = Math.max(0, Math.min(M - 2, (int) y));
    int i = iy * N + ix + off;
    float fx = x - ix, fy = y - iy;
    return (1 - fy) * ((1 - fx) * grid[i] + fx * grid[i + 1])
        + fy * ((1 - fx) * grid[i + N] + fx * grid[i + N + 1]);
  }

  static int sample(int[] src, int w, int h, float x, float y) {
    if (x < 0 || y < 0 || x > w - 1 || y > h - 1) return -1;
    int ix = (int) x,
        iy = (int) y,
        i = iy * w + ix,
        j = ix < w - 1 ? i + 1 : i,
        z = iy < h - 1 ? w : 0;
    int fx = (int) ((x - ix) * 256), fy = (int) ((y - iy) * 256);
    return Vision.blend(
        Vision.blend(src[i], src[j], fx), Vision.blend(src[i + z], src[j + z], fx), fy);
  }
}
