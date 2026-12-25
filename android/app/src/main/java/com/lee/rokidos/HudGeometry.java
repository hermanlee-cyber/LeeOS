package com.lee.rokidos;
/** Panel takes two ninths of usable height; count only complete text lines. */
final class HudGeometry {
 static int panelHeight(int height,int outerPadding){return Math.max(0,(height-outerPadding)*2/9);}
 static int pageLines(int height,int outerPadding,int footerAndBodyPadding,int lineHeight){
  if(lineHeight<=0)throw new IllegalArgumentException("lineHeight");
  return Math.max(1,Math.min(8,(panelHeight(height,outerPadding)-footerAndBodyPadding)/lineHeight));
 }
}
