import Foundation
let input = String(data: FileHandle.standardInput.readDataToEndOfFile(), encoding: .utf8) ?? ""
let output = input.applyingTransform(StringTransform("Hans-Hant"), reverse: false) ?? input
FileHandle.standardOutput.write(Data(output.utf8))
