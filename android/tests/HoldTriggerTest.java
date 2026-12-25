package com.lee.rokidos;
public class HoldTriggerTest {
 public static void main(String[] args){
   assert HoldTrigger.begin(true,0,false);
   assert !HoldTrigger.begin(false,0,false);
   assert !HoldTrigger.begin(true,1,false);
   assert !HoldTrigger.begin(true,0,true);
   System.out.println("Hold onset only / repeat and release tests passed");
 }
}
