import Foundation
import Photos
import ImageIO
let args=CommandLine.arguments
func done(_ code:Int32,_ message:String)->Never{print(message);exit(code)}
guard args.count==2 || args.count==3 else{done(2,"Invalid arguments")}
if args[1]=="authorize" && args.count==2{
    PHPhotoLibrary.requestAuthorization(for:.addOnly){status in
        done(status == .authorized ? 0:3,status == .authorized ? "Add-only authorized":"Add-only not authorized")
    }
    RunLoop.main.run()
}
guard args.count==3,args[1]=="import-one" else{done(2,"Invalid arguments")}
let parent=URL(fileURLWithPath:"/path/to/private/photo-inbox",isDirectory:true).standardizedFileURL
let input=URL(fileURLWithPath:args[2]).standardizedFileURL
let isVideo=input.pathExtension=="mp4"
guard input.deletingLastPathComponent()==parent,
      (input.pathExtension=="jpg" || isVideo),
      UUID(uuidString:input.deletingPathExtension().lastPathComponent) != nil,
      input.resolvingSymlinksInPath()==input,
      let info=try? input.resourceValues(forKeys:[.isRegularFileKey,.fileSizeKey,.isSymbolicLinkKey]),
      info.isRegularFile==true,info.isSymbolicLink==false,
      (info.fileSize ?? 0)>=(isVideo ? 12 : 4),
      (info.fileSize ?? 0)<=(isVideo ? 512*1024*1024 : 32*1024*1024) else{done(2,"Not a verified real inbox media file")}
if isVideo {
    guard let fh=try? FileHandle(forReadingFrom:input),let prefix=try? fh.read(upToCount:12),
          prefix.count>=12, String(data:prefix.subdata(in:4..<8),encoding:.ascii)=="ftyp"
    else{done(2,"Not a verified real inbox media file")}
    try? fh.close()
}else{
    guard let source=CGImageSourceCreateWithURL(input as CFURL,nil),
          CGImageSourceGetType(source) as String?=="public.jpeg" else{done(2,"Not a verified real inbox JPEG")}
}
guard PHPhotoLibrary.authorizationStatus(for: .addOnly) == .authorized else{done(3,"Add-only authorization required")}
PHPhotoLibrary.shared().performChanges({
    let req=PHAssetCreationRequest.forAsset()
    let options=PHAssetResourceCreationOptions()
    options.shouldMoveFile=false
    options.originalFilename=input.lastPathComponent
    req.addResource(with:isVideo ? .video : .photo,fileURL:input,options:options)
},completionHandler:{ok,_ in done(ok ? 0:4,ok ? "Photos saved":"Photos import uncertain/failure; keep original")})
RunLoop.main.run()
