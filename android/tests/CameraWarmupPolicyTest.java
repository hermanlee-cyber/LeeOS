package com.lee.rokidos;
public final class CameraWarmupPolicyTest {
 public static void main(String[]args){
  assert !CameraWarmupPolicy.ready(100,6,true,true,false,false);
  assert !CameraWarmupPolicy.ready(1000,2,true,true,false,false);
  assert CameraWarmupPolicy.ready(800,4,true,true,false,false);
  assert !CameraWarmupPolicy.ready(800,4,true,false,false,true);
  assert CameraWarmupPolicy.ready(1200,4,true,false,false,true);
  assert !CameraWarmupPolicy.ready(2999,20,false,false,false,false);
  assert CameraWarmupPolicy.ready(3000,20,false,false,false,false);
  assert !CameraWarmupPolicy.ready(4000,0,false,false,true,true);
  System.out.println("PASS: bounded actual preview frames, AE/AWB convergence, unavailable-state fallback, no-frame rejection");
 }
}
