import Foundation
import CoreImage
import CoreImage.CIFilterBuiltins
import ImageIO
import UniformTypeIdentifiers
guard CommandLine.arguments.count == 3,
      let bytes = try? Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1])) else { exit(1) }
let filter = CIFilter.qrCodeGenerator()
filter.message = bytes
filter.correctionLevel = "M"
guard let raw = filter.outputImage else { exit(2) }
let code = raw.transformed(by: CGAffineTransform(scaleX: 8, y: 8))
let padded = code.extent.insetBy(dx: -32, dy: -32)
let white = CIImage(color: .white).cropped(to: padded)
let output = code.composited(over: white)
let ctx=CIContext()
guard let img = ctx.createCGImage(output, from: padded),
      let dst = CGImageDestinationCreateWithURL(URL(fileURLWithPath: CommandLine.arguments[2]) as CFURL,UTType.png.identifier as CFString,1,nil) else { exit(3) }
CGImageDestinationAddImage(dst,img,nil)
guard CGImageDestinationFinalize(dst) else { exit(4) }
