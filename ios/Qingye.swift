import SwiftUI
import VisionKit
import PhotosUI
import Vision
import UIKit

@main
struct QingyeApp: App {
    var body: some Scene {
        WindowGroup {
            ScanView().tint(Color(red: 0.02, green: 0.38, blue: 0.31))
        }
    }
}

private struct Sheet: Identifiable {
    let id = UUID()
    var photo: UIImage
    var text = ""
}

private struct Export: Identifiable {
    let id = UUID()
    let file: URL
}

private struct ScanView: View {
    @State private var sheets: [Sheet] = []
    @State private var picked: [PhotosPickerItem] = []
    @State private var showCamera = false
    @State private var busy = false
    @State private var notice = "仅在本机处理。退出前请导出文件。"
    @State private var output: Export?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button { showCamera = true } label: {
                        Label("拍照扫描", systemImage: "doc.viewfinder")
                    }
                    .disabled(sheets.count >= 24 || !VNDocumentCameraViewController.isSupported)
                    PhotosPicker(selection: $picked, maxSelectionCount: max(1, 24 - sheets.count), selectionBehavior: .ordered, matching: .images) {
                        Label("从相册导入", systemImage: "photo.on.rectangle")
                    }
                    .disabled(sheets.count >= 24)
                    if busy { ProgressView() }
                    Text(notice).font(.footnote).foregroundStyle(.secondary)
                }
                Section("共 \(sheets.count) 页") {
                    ForEach(sheets) { page in
                        if let index = sheets.firstIndex(where: { $0.id == page.id }) {
                            VStack(alignment: .leading, spacing: 10) {
                                Image(uiImage: page.photo).resizable().scaledToFit()
                                    .frame(maxWidth: .infinity, maxHeight: 320)
                                HStack {
                                    Text("第 \(index + 1) 页").foregroundStyle(.secondary)
                                    Spacer()
                                    Button("旋转") { rotate(index) }
                                    Button("识别文字") { recognize(index) }
                                }.buttonStyle(.borderless)
                                if !page.text.isEmpty {
                                    Text(page.text).textSelection(.enabled)
                                    ShareLink(item: page.text) { Label("分享文字", systemImage: "square.and.arrow.up") }
                                        .buttonStyle(.borderless)
                                }
                            }.padding(.vertical, 5)
                        }
                    }
                    .onDelete { sheets.remove(atOffsets: $0) }
                    .onMove { sheets.move(fromOffsets: $0, toOffset: $1) }
                }
            }
            .navigationTitle("青页扫描")
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { EditButton() }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("导出 PDF") { exportPDF() }.disabled(sheets.isEmpty)
                }
            }
            .disabled(busy)
            .onChange(of: picked) { items in
                guard !items.isEmpty else { return }
                busy = true
                Task { @MainActor in
                    var missed = 0
                    for item in items {
                        if sheets.count < 24, let bytes = try? await item.loadTransferable(type: Data.self),
                           let image = UIImage(data: bytes) {
                            sheets.append(Sheet(photo: Self.fit(image)))
                        } else { missed += 1 }
                    }
                    picked = []
                    busy = false
                    notice = missed == 0 ? "点编辑可调整顺序，退出前请先导出。" : "有 \(missed) 张未加入。最多 24 页，请检查格式。"
                }
            }
            .fullScreenCover(isPresented: $showCamera) {
                Camera(limit: max(0, 24 - sheets.count)) { photos, status in
                    showCamera = false
                    sheets.append(contentsOf: photos.map { Sheet(photo: $0) })
                    notice = status
                }.ignoresSafeArea()
            }
            .sheet(item: $output, onDismiss: { output = nil }) { item in
                ShareFile(file: item.file)
            }
        }
    }

    static func fit(_ image: UIImage) -> UIImage {
        let size = image.size
        let factor = min(image.scale, 2000 / max(1, max(size.width, size.height)))
        let dim = CGSize(width: max(1, (size.width * factor).rounded()), height: max(1, (size.height * factor).rounded()))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: dim, format: format).image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: dim))
            image.draw(in: CGRect(origin: .zero, size: dim))
        }
    }

    private func rotate(_ index: Int) {
        guard let cg = sheets[index].photo.cgImage else { return }
        sheets[index].photo = Self.fit(UIImage(cgImage: cg, scale: 1, orientation: .right))
        sheets[index].text = ""
    }

    private func recognize(_ index: Int) {
        guard let cg = sheets[index].photo.cgImage else { return }
        let id = sheets[index].id
        busy = true
        Task { @MainActor in
            defer { busy = false }
            do {
                let text = try await Task.detached(priority: .userInitiated) { () throws -> String in
                    let request = VNRecognizeTextRequest()
                    request.recognitionLevel = .accurate
                    request.recognitionLanguages = ["zh-Hans", "en-US"]
                    request.usesLanguageCorrection = true
                    try VNImageRequestHandler(cgImage: cg, options: [:]).perform([request])
                    return (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
                }.value
                guard let i = sheets.firstIndex(where: { $0.id == id }) else { return }
                sheets[i].text = text
                notice = text.isEmpty ? "未识别到文字，请旋转或重新扫描。" : "识别完成。PDF 按图片导出，文字可单独分享。"
            } catch { notice = error.localizedDescription }
        }
    }

    private func exportPDF() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("青页扫描-\(UUID().uuidString.prefix(8)).pdf")
        let bounds = CGRect(x: 0, y: 0, width: 595, height: 842)
        do {
            try UIGraphicsPDFRenderer(bounds: bounds).writePDF(to: url) { ctx in
                for sheet in sheets {
                    ctx.beginPage()
                    let s = sheet.photo.size
                    let scale = min(bounds.width/s.width, bounds.height/s.height)
                    let w = s.width*scale, h = s.height*scale
                    sheet.photo.draw(in: CGRect(x: (595-w)/2, y: (842-h)/2, width: w, height: h))
                }
            }
            output = Export(file: url)
        } catch { notice = error.localizedDescription }
    }
}

private struct Camera: UIViewControllerRepresentable {
    let limit: Int
    let done: ([UIImage], String) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let vc = VNDocumentCameraViewController()
        vc.delegate = context.coordinator
        return vc
    }
    func updateUIViewController(_ vc: VNDocumentCameraViewController, context: Context) {}
    @MainActor final class Coordinator: NSObject, VNDocumentCameraViewControllerDelegate {
        let owner: Camera
        init(_ owner: Camera) { self.owner = owner }
        func documentCameraViewControllerDidCancel(_ controller: VNDocumentCameraViewController) {
            owner.done([], "已取消拍照。")
        }
        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFailWithError error: Error) {
            owner.done([], error.localizedDescription)
        }
        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFinishWith scan: VNDocumentCameraScan) {
            let count = min(owner.limit, scan.pageCount)
            let photos = (0..<count).map { i in autoreleasepool { ScanView.fit(scan.imageOfPage(at: i)) } }
            owner.done(photos, count == scan.pageCount ? "已扫描 \(count) 页。" : "每次最多 24 页。本次只加入前 \(count) 页。")
        }
    }
}

private struct ShareFile: UIViewControllerRepresentable {
    let file: URL
    func makeUIViewController(context: Context) -> UIActivityViewController {
        let vc = UIActivityViewController(activityItems: [file], applicationActivities: nil)
        let url = file
        vc.completionWithItemsHandler = { _, _, _, _ in try? FileManager.default.removeItem(at: url) }
        return vc
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}
