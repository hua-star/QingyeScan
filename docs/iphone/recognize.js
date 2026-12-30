// Local PP-OCRv4 with single-threaded ONNX Runtime Web. All resources are same-origin.
let engine;
async function load() {
  const ort = await import("./ocr/ort.wasm.min.mjs");
  ort.env.wasm.numThreads = 1;
  ort.env.wasm.proxy = false;
  ort.env.wasm.wasmPaths = new URL("./ocr/", import.meta.url).href;
  const session = (kind) =>
    ort.InferenceSession.create("./ocr/ch_PP-OCRv4_" + kind + "_infer.onnx", {
      executionProviders: ["wasm"],
      enableCpuMemArena: false,
    });
  const det = await session("det"),
    rec = await session("rec");
  const words = (await (await fetch("./ocr/chars.txt")).text())
    .replace(/\r/g, "")
    .trimEnd()
    .split("\n");
  return { ort, det, rec, words };
}
function regions(m, w, h) {
  const q = new Int32Array(w * h),
    boxes = [];
  for (let i = 0; i < m.length; i++) {
    if (m[i] < 0.29) continue;
    q[0] = i;
    let sum = m[i],
      end = 1,
      l = w,
      r = 0,
      t = h,
      b = 0;
    m[i] = 0;
    for (let j = 0; j < end; j++) {
      const x = q[j] % w,
        y = Math.floor(q[j] / w);
      l = Math.min(l, x);
      r = Math.max(r, x);
      t = Math.min(t, y);
      b = Math.max(b, y);
      for (let v = Math.max(y - 1, 0); v <= Math.min(y + 1, h - 1); v++)
        for (let u = Math.max(x - 1, 0); u <= Math.min(x + 1, w - 1); u++) {
          let k = v * w + u;
          if (m[k] >= 0.29) {
            sum += m[k];
            m[k] = 0;
            q[end++] = k;
          }
        }
    }
    if (end < 10 || sum / end < 0.49 || r - l < 3 || b - t < 2) continue;
    const pad = Math.max(
      2,
      Math.round((0.77 * (b - t + 1) * (r - l + 1)) / (b - t + r - l + 2)),
    );
    boxes.push([
      Math.max(0, l - pad),
      Math.max(0, t - pad),
      Math.min(w, r + pad + 1),
      Math.min(h, b + pad + 1),
    ]);
  }
  return boxes.sort((a, b) => a[1] - b[1] || a[0] - b[0]);
}
export async function ocr(source, progress) {
  try {
    engine ??= load();
    await engine;
  } catch (e) {
    engine = null;
    throw e;
  }
  const { ort, det, rec, words } = await engine;
  const w = source.width,
    h = source.height,
    ratio = Math.min(2, 960 / Math.max(w, h));
  const dim = (n) => Math.max(32, Math.round((n * ratio) / 32) * 32);
  const dw = dim(w),
    dh = dim(h);
  const work = document.createElement("canvas");
  async function infer(session, x, y, width, height, cw, ch, pad = cw) {
    work.width = cw;
    work.height = ch;
    const ctx = work.getContext("2d", { willReadFrequently: true });
    ctx.drawImage(source, x, y, width, height, 0, 0, cw, ch);
    const px = ctx.getImageData(0, 0, cw, ch).data,
      n = pad * ch,
      a = new Float32Array(3 * n);
    for (let j = 0, k = 0; j < ch; j++)
      for (let i = 0; i < cw; i++, k += 4) {
        let p = j * pad + i;
        for (let s = 0; s < 3; s++) a[s * n + p] = px[k + 2 - s] / 127.5 - 1;
      }
    const tensor = new ort.Tensor("float32", a, [1, 3, ch, pad]);
    try {
      const out = await session.run({ [session.inputNames[0]]: tensor });
      const t = out[session.outputNames[0]],
        arr = t.data.slice();
      t.dispose();
      return arr;
    } finally {
      tensor.dispose();
    }
  }
  try {
    const boxes = regions(await infer(det, 0, 0, w, h, dw, dh), dw, dh);
    if (!boxes.length && w > h * 1.5) boxes.push([0, 0, dw, dh]);
    if (boxes.length > 350) throw Error("检测到的行数过多，请裁边后分区识别。");
    const vocab = words.length + 2,
      lines = [];
    let idx = 0;
    for (const [l, t, r, b] of boxes) {
      progress("识别第 " + ++idx + " / " + boxes.length + " 行…");
      if (idx % 4 === 1)
        await new Promise((resolve) => requestAnimationFrame(resolve));
      const width = ((r - l) * w) / dw,
        height = ((b - t) * h) / dh;
      const size = Math.min(
        1504,
        Math.max(8, Math.ceil((width * 48) / height)),
      );
      const scores = await infer(
        rec,
        (l * w) / dw,
        (t * h) / dh,
        width,
        height,
        size,
        48,
        Math.max(320, Math.ceil(size / 8) * 8),
      );
      if (scores.length % vocab) throw Error("模型和字典不匹配");
      let prev = -1,
        s = "",
        total = 0,
        count = 0;
      for (let i = 0; i < scores.length; i += vocab) {
        let k = 0;
        for (let j = 1; j < vocab; j++)
          if (scores[i + j] > scores[i + k]) k = j;
        if (k && k !== prev) {
          s += k === vocab - 1 ? " " : words[k - 1];
          total += scores[i + k];
          count++;
        }
        prev = k;
      }
      if (s.trim() && total >= count * 0.47) lines.push(s.trim());
    }
    return lines.join("\n");
  } finally {
    work.width = work.height = 1;
  }
}
