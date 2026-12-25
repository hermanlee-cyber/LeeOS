package com.lee.rokidos;
public final class HudGeometryTest {
 public static void main(String[] args){
  assert HudGeometry.panelHeight(640,24)==136;
  assert HudGeometry.pageLines(640,24,59,30)==2;
  assert HudGeometry.pageLines(400,16,39,24)==1;
  assert HudGeometry.pageLines(100,16,39,24)==1;
  System.out.println("HUD bottom two-ninths geometry tests passed");
 }
}
