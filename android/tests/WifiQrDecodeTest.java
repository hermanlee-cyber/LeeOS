package com.lee.rokidos;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.QRCodeWriter;
public final class WifiQrDecodeTest {
 public static void main(String[] args)throws Exception {
  String payload="WIFI:T:WPA;S:SyntheticTest;P:example123;;";
  BitMatrix m=new QRCodeWriter().encode(payload,BarcodeFormat.QR_CODE,320,320);
  byte[] data=new byte[320*320];
  for(int y=0;y<320;y++)for(int x=0;x<320;x++)data[y*320+x]=(byte)(m.get(x,y)?0:255);
  Result r=new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new PlanarYUVLuminanceSource(data,320,320,0,0,320,320,false))));
  if(!WifiQrData.parse(r.getText()).ssid.equals("SyntheticTest"))throw new AssertionError();
  System.out.println("Synthetic QR image decode: PASS");
 }
}
