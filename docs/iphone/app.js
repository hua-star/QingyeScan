import { ocr } from "./recognize.js";
const $ = (id) => document.getElementById(id),
  pages = [],
  view = $("view");
const message = (text) => ($("status").textContent = text);
let index = -1,
  crop = null,
  drag = null,
  working = false,
  currentFile,
  url;
function canvas(w, h) {
  const c = document.createElement("canvas");
  c.width = w;
  c.height = h;
  return c;
}
const blob = (c, q = 0.92) =>
  new Promise((resolve, reject) =>
    c.toBlob(
      (b) => (b ? resolve(b) : reject(Error("设备内存不足，请分批处理。"))),
      "image/jpeg",
      q,
    ),
  );
function thumbnail(c) {
  const t = canvas(84, 84);
  t.getContext("2d").drawImage(c, 0, 0, 84, 84);
  const src = t.toDataURL("image/jpeg", 0.75);
  t.width = t.height = 1;
  return src;
}
async function decode(file) {
  const u = URL.createObjectURL(file),
    im = new Image();
  try {
    im.src = u;
    await im.decode();
    const z = Math.min(1, 2240 / Math.max(im.naturalWidth, im.naturalHeight));
    const c = canvas(
      Math.max(1, Math.round(im.naturalWidth * z)),
      Math.max(1, Math.round(im.naturalHeight * z)),
    );
    const ctx = c.getContext("2d");
    ctx.fillStyle = "white";
    ctx.fillRect(0, 0, c.width, c.height);
    ctx.drawImage(im, 0, 0, c.width, c.height);
    return c;
  } finally {
    im.src = "";
    URL.revokeObjectURL(u);
  }
}
async function run(fn) {
  if (working) return;
  working = true;
  $("editor").inert = $("intro").inert = true;
  $("pick").disabled = $("camera").disabled = true;
  try {
    await fn();
  } catch (e) {
    message(e.message || "处理失败，请换一张图片再试。");
  } finally {
    working = false;
    $("editor").inert = $("intro").inert = false;
    $("pick").disabled = $("camera").disabled = false;
  }
}
function adjust(c) {
  const w = c.width,
    h = c.height,
    ctx = c.getContext("2d");
  const image = ctx.getImageData(0, 0, w, h),
    data = image.data;
  // Estimate paper using the lightest pixels in a coarse, interpolated grid.
  const s = Math.max(20, Math.floor(Math.max(w, h) / 32)),
    nx = Math.ceil(w / s) + 1,
    ny = Math.ceil(h / s) + 1;
  const grid = new Float32Array(nx * ny);
  for (let j = 0; j < ny; j++)
    for (let i = 0; i < nx; i++) {
      let peak = 40;
      for (let y = Math.max(0, j * s - s); y < Math.min(h, j * s + s); y += 3)
        for (
          let x = Math.max(0, i * s - s);
          x < Math.min(w, i * s + s);
          x += 3
        ) {
          const k = (y * w + x) * 4;
          peak = Math.max(peak, (data[k] + data[k + 1] * 2 + data[k + 2]) / 4);
        }
      grid[j * nx + i] = peak;
    }
  for (let y = 0; y < h; y++)
    for (let x = 0; x < w; x++) {
      const i = x / s,
        j = y / s,
        t = i % 1,
        u = j % 1,
        k = Math.floor(j) * nx + Math.floor(i);
      const base =
        (grid[k] * (1 - t) + grid[k + 1] * t) * (1 - u) +
        (grid[k + nx] * (1 - t) + grid[k + nx + 1] * t) * u;
      const off = (y * w + x) * 4;
      for (let n = off; n < off + 3; n++)
        data[n] = ((data[n] * 255) / base - 172) * 1.34 + 193;
    }
  ctx.putImageData(image, 0, 0);
}
async function render(page) {
  const im = await decode(page.source),
    [x, y, w, h] = page.clip;
  const width = Math.max(1, Math.round(w * im.width)),
    height = Math.max(1, Math.round(h * im.height));
  const c = page.turn % 2 ? canvas(height, width) : canvas(width, height);
  const g = c.getContext("2d");
  g.translate(c.width / 2, c.height / 2);
  g.rotate((page.turn * Math.PI) / 2);
  g.drawImage(
    im,
    x * im.width,
    y * im.height,
    w * im.width,
    h * im.height,
    -width / 2,
    -height / 2,
    width,
    height,
  );
  im.width = im.height = 1;
  if (page.enhance) adjust(c);
  return c;
}
function draw(source) {
  const size = Math.min(1, 1080 / Math.max(source.width, source.height));
  view.width = Math.max(1, Math.round(source.width * size));
  view.height = Math.max(1, Math.round(source.height * size));
  view.getContext("2d").drawImage(source, 0, 0, view.width, view.height);
}
async function show() {
  const p = pages[index];
  $("editor").hidden = !p;
  $("empty").hidden = $("intro").hidden = !!p;
  if (!p) {
    view.width = view.height = 1;
    $("thumbs").replaceChildren();
    message("照片在本机处理，不上传。退出前请导出。");
    return;
  }
  const c = await render(p);
  draw(c);
  p.thumb = thumbnail(c);
  c.width = c.height = 1;
  $("count").textContent = "第 " + (index + 1) + " / " + pages.length + " 页";
  $("enhance").setAttribute("aria-pressed", String(p.enhance));
  $("left").disabled = !index;
  $("right").disabled = index === pages.length - 1;
  $("words").hidden = p.text === undefined;
  $("text").value = p.text || "";
  $("thumbs").replaceChildren(
    ...pages.map((page, i) => {
      const b = document.createElement("button"),
        im = new Image(),
        n = document.createElement("span");
      im.src = page.thumb;
      im.alt = "";
      n.textContent = i + 1;
      b.append(im, n);
      b.className = i === index ? "selected" : "";
      b.onclick = () =>
        run(async () => {
          cancelCrop();
          index = i;
          await show();
        });
      return b;
    }),
  );
  const btn = $("thumbs").children[index];
  $("thumbs").scrollLeft = btn.offsetLeft - $("thumbs").offsetLeft - 100;
  message("更改只保存在当前页面，离开前请导出。");
}
async function load(input) {
  const files = Array.from(input.files);
  input.value = "";
  cancelCrop();
  let skipped = 0;
  for (const f of files) {
    if (pages.length >= 24) {
      skipped++;
      continue;
    }
    try {
      message("正在读取图片…");
      const im = await decode(f);
      const page = {
        source: await blob(im, 0.96),
        clip: [0, 0, 1, 1],
        turn: 0,
        enhance: false,
        thumb: thumbnail(im),
      };
      im.width = im.height = 1;
      pages.push(page);
      index = pages.length - 1;
    } catch {
      skipped++;
    }
  }
  await show();
  if (skipped)
    message(
      "有 " + skipped + " 张未导入。每次最多 24 张，请检查图片格式或分批操作。",
    );
}
for (const id of ["camera", "pick"])
  $(id).onchange = () => run(() => load($(id)));
$("how").onclick = () => $("install").showModal();
$("close").onclick = () => $("install").close();
if (matchMedia("(display-mode: standalone)").matches || navigator.standalone)
  $("how").textContent = "使用帮助";
function cancelCrop() {
  if (crop) draw(crop.base);
  crop = drag = null;
  view.classList.remove("cropping");
  $("crop").textContent = "裁边";
}
function drawCrop() {
  const {
    base,
    box: [x, y, w, h],
  } = crop;
  draw(base);
  const g = view.getContext("2d");
  g.fillStyle = "#001f2099";
  g.fillRect(0, 0, view.width, view.height);
  g.drawImage(base, x, y, w, h, x, y, w, h);
  g.strokeStyle = "#9cf584";
  g.lineWidth = Math.max(2, view.width / 160);
  g.strokeRect(x, y, w, h);
}
$("crop").onclick = () =>
  run(async () => {
    if (!crop) {
      const base = canvas(view.width, view.height);
      base.getContext("2d").drawImage(view, 0, 0);
      crop = { base, box: [0, 0, base.width, base.height] };
      view.classList.add("cropping");
      $("crop").textContent = "完成";
      message("在图片上拖出保留范围，再点“完成”。可重新拖选。");
      drawCrop();
      return;
    }
    const p = pages[index];
    let [x, y, w, h] = crop.box;
    x /= view.width;
    y /= view.height;
    w /= view.width;
    h /= view.height;
    for (let i = 0; i < p.turn; i++) [x, y, w, h] = [y, 1 - x - w, h, w];
    const [a, b, c, d] = p.clip;
    p.clip = [a + Math.max(0, x) * c, b + Math.max(0, y) * d, w * c, h * d];
    p.text = undefined;
    cancelCrop();
    await show();
  });
function point(e) {
  const r = view.getBoundingClientRect(),
    bounded = (n) => Math.min(1, Math.max(0, n));
  return [
    bounded((e.clientX - r.left) / r.width) * view.width,
    bounded((e.clientY - r.top) / r.height) * view.height,
  ];
}
view.onpointerdown = (e) => {
  if (crop) {
    drag = point(e);
    view.setPointerCapture(e.pointerId);
  }
};
view.onpointermove = (e) => {
  if (!crop || !drag) return;
  const [a, b] = drag,
    [x, y] = point(e);
  if (Math.abs(a - x) < 8 || Math.abs(b - y) < 8) return;
  crop.box = [Math.min(a, x), Math.min(b, y), Math.abs(a - x), Math.abs(b - y)];
  drawCrop();
};
view.onpointerup = view.onpointercancel = () => {
  drag = null;
};
for (const id of ["rotate", "enhance", "reset", "left", "right", "remove"])
  $(id).onclick = () =>
    run(async () => {
      cancelCrop();
      const p = pages[index];
      if (id === "remove") {
        if (!confirm("从当前扫描移除此页？相册原件会保留。")) return;
        pages.splice(index, 1);
        index = Math.min(index, pages.length - 1);
      } else if (id === "left" || id === "right") {
        const next = index + (id === "left" ? -1 : 1);
        [pages[next], pages[index]] = [pages[index], pages[next]];
        index = next;
      } else {
        if (id === "rotate") p.turn = (p.turn + 1) % 4;
        if (id === "enhance") p.enhance = !p.enhance;
        if (id === "reset")
          Object.assign(p, { clip: [0, 0, 1, 1], turn: 0, enhance: false });
      }
      await show();
    });
$("recognize").onclick = () =>
  run(async () => {
    cancelCrop();
    const p = pages[index];
    if (p.text && !confirm("重新识别并覆盖本页已编辑的文字？")) return;
    message("正在加载本机识别引擎，首次使用需联网下载约 27 MB…");
    const c = await render(p);
    try {
      const text = await ocr(c, message);
      p.text = text;
      $("text").value = text;
      $("words").hidden = false;
      message(
        text
          ? "识别完成。请校对后复制或导出 TXT。"
          : "未识别到清晰文字，请试试旋转或增强。",
      );
    } catch (e) {
      message("文字识别未完成。请检查网络，或更新 Safari 后重试。");
      console.error(e);
    } finally {
      c.width = c.height = 1;
    }
  });
$("text").oninput = () => {
  pages[index].text = $("text").value;
};
$("copy").onclick = async () => {
  try {
    await navigator.clipboard.writeText($("text").value);
    message("已复制本页文字。");
  } catch {
    $("text").select();
    message("请长按选中文字后复制。");
  }
};
function save(blob, name) {
  currentFile = new File([blob], name, { type: blob.type });
  url = URL.createObjectURL(blob);
  $("filename").textContent =
    name + " · " + Math.ceil(blob.size / 1024) + " KB";
  $("share").hidden = !navigator.canShare?.({ files: [currentFile] });
  $("download").href = url;
  $("download").download = name;
  $("save").showModal();
}
$("share").onclick = async () => {
  try {
    await navigator.share({ files: [currentFile] });
  } catch (e) {
    if (e.name !== "AbortError")
      $("filename").textContent = "无法调用共享，请选择直接下载。";
  }
};
$("done").onclick = () => $("save").close();
$("save").onclose = () => {
  const old = url;
  setTimeout(() => URL.revokeObjectURL(old), 30000);
  currentFile = null;
};
$("txt").onclick = () =>
  save(
    new Blob(["\ufeff", $("text").value], { type: "text/plain" }),
    "青页扫描-" + (index + 1) + ".txt",
  );
$("jpg").onclick = () =>
  run(async () => {
    cancelCrop();
    const c = await render(pages[index]);
    try {
      save(await blob(c), "青页扫描-" + (index + 1) + ".jpg");
    } finally {
      c.width = c.height = 1;
    }
  });
async function makePDF() {
  const chunks = [],
    offsets = [0];
  let size = 0;
  function put(chunk) {
    chunks.push(chunk);
    size += typeof chunk === "string" ? chunk.length : chunk.size;
  }
  function object(id, value) {
    offsets[id] = size;
    put(id + " 0 obj\n" + value + "\nendobj\n");
  }
  put("%PDF-1.4\n");
  object(1, "<< /Type /Catalog /Pages 2 0 R >>");
  object(
    2,
    "<< /Type /Pages /Count " +
      pages.length +
      " /Kids [" +
      pages.map((_, i) => 3 + 3 * i + " 0 R").join(" ") +
      "] >>",
  );
  for (let i = 0; i < pages.length; i++) {
    message("正在生成 PDF，第 " + (i + 1) + " / " + pages.length + " 页…");
    const c = await render(pages[i]),
      w = c.width,
      h = c.height,
      photo = await blob(c);
    c.width = c.height = 1;
    const page = 3 + i * 3,
      [W, H] = w > h ? [842, 595] : [595, 842],
      s = Math.min(W / w, H / h);
    const draw =
      "q " +
      [w * s, 0, 0, h * s, (W - w * s) / 2, (H - h * s) / 2]
        .map((x) => x.toFixed(3))
        .join(" ") +
      " cm /Im Do Q\n";
    object(
      page,
      "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " +
        W +
        " " +
        H +
        "] /Resources << /XObject << /Im " +
        (page + 1) +
        " 0 R >> >> /Contents " +
        (page + 2) +
        " 0 R >>",
    );
    offsets[page + 1] = size;
    put(
      page +
        1 +
        " 0 obj\n<< /Type /XObject /Subtype /Image /Width " +
        w +
        " /Height " +
        h +
        " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " +
        photo.size +
        " >>\nstream\n",
    );
    put(photo);
    put("\nendstream\nendobj\n");
    object(
      page + 2,
      "<< /Length " + draw.length + " >>\nstream\n" + draw + "endstream",
    );
  }
  const xref = size;
  put("xref\n0 " + offsets.length + "\n0000000000 65535 f \n");
  for (const offset of offsets.slice(1))
    put(String(offset).padStart(10, "0") + " 00000 n \n");
  put(
    "trailer\n<< /Size " +
      offsets.length +
      " /Root 1 0 R >>\nstartxref\n" +
      xref +
      "\n%%EOF\n",
  );
  return new Blob(chunks, { type: "application/pdf" });
}
$("pdf").onclick = () =>
  run(async () => {
    cancelCrop();
    save(await makePDF(), "青页扫描-" + pages.length + "页.pdf");
    message("PDF 已生成，请保存后再退出。");
  });
if ("serviceWorker" in navigator)
  navigator.serviceWorker
    .register("./sw.js")
    .catch(() => message("此浏览器未启用离线缓存。请保持网络连接。"));
