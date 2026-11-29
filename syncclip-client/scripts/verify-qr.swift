// Внешняя проверка QR: декодирует PNG системным CoreImage/Vision.
// Запуск: swift scripts/verify-qr.swift path/to/qr.png
import Foundation
import CoreImage

guard CommandLine.arguments.count > 1 else {
    FileHandle.standardError.write(Data("usage: verify-qr.swift <png>\n".utf8))
    exit(2)
}
let url = URL(fileURLWithPath: CommandLine.arguments[1])
guard let image = CIImage(contentsOf: url) else {
    FileHandle.standardError.write(Data("cannot read image\n".utf8))
    exit(2)
}
let detector = CIDetector(
    ofType: CIDetectorTypeQRCode,
    context: CIContext(),
    options: [CIDetectorAccuracy: CIDetectorAccuracyHigh]
)
let features = detector?.features(in: image) as? [CIQRCodeFeature] ?? []
guard let payload = features.compactMap({ $0.messageString }).first else {
    FileHandle.standardError.write(Data("no QR code found\n".utf8))
    exit(1)
}
print(payload)
