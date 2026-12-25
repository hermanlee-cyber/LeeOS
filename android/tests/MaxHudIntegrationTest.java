package com.lee.rokidos;
import java.util.UUID;
public class MaxHudIntegrationTest{
 static class Store implements MaxHudReceiver.Store{byte[] b;public void write(byte[] v){b=v;}public byte[] read(){return b;}}
 public static void main(String[]args)throws Exception{Store s=new Store();long now=System.currentTimeMillis();MaxHudReceiver r=new MaxHudReceiver(s,"max-local",0);for(int n=1;n<=51;n++){String id=UUID.randomUUID().toString();MaxHudReceiver.Event e=new MaxHudReceiver.Event(false,"max-local",id,n,"max-local:"+n,now,"測試"+n);assert r.receive(e,now)==MaxHudReceiver.Receipt.COMMITTED_ACK;r=new MaxHudReceiver(s,"max-local",0);assert r.receive(e,now)==MaxHudReceiver.Receipt.DUPLICATE_ACK;}
 assert r.pendingCount()==51;assert r.nextDisplay(new MaxHudReceiver.Gate(true,true,true,true,false,false),now,0)==null;
 for(int n=1;n<=51;n++){long t=n*8000L;MaxHudReceiver.Display d=r.nextDisplay(new MaxHudReceiver.Gate(true,true,false,false,false,false),now,t);assert d.visibleUntilElapsed==t+8000&&d.text.equals("測試"+n);assert r.nextDisplay(new MaxHudReceiver.Gate(true,true,false,false,false,false),now,t+7999)==null;}assert r.pendingCount()==0;System.out.println("PASS integrated: 51 retries, restart, defer, 8 seconds");}}
