package com.lee.rokidos;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
/** Set these only from one user-requested stock shutter metadata observation. */
final class StockPhotoScope {
    static final String OWNER="", PATH="";
    static boolean configured(){return validSource(OWNER,PATH);}
    static boolean validSource(String owner,String path){
        return owner!=null&&owner.matches("[a-zA-Z][a-zA-Z0-9_.]{2,150}")&&!owner.equals("com.lee.rokidos")
            &&path!=null&&path.startsWith("DCIM/")&&path.endsWith("/")&&!path.contains("..")
            &&!path.toLowerCase(java.util.Locale.ROOT).contains("screenshot");
    }
    static boolean eligible(String owner,String path,String expectedOwner,String expectedPath,long generation,long baseline,boolean pending,boolean trashed,String mime,String name,long addedSeconds){
        // Stock MediaStore rows may omit owner. Admit only the observed exact folder,
        // camera filename format and near-capture indexing time, never another owner.
        return validSource(expectedOwner,expectedPath)&&(owner==null||owner.isEmpty()||expectedOwner.equals(owner))
            &&expectedPath.equals(path)&&generation>baseline&&!pending&&!trashed&&"image/jpeg".equals(mime)
            &&stockName(name,addedSeconds);
    }
    static boolean stockName(String name,long addedSeconds){
        if(name==null||!name.matches("img-[0-9]{8}-[0-9]{6}-[0-9a-fA-F]{2}-[PN][0-9]{1,3}-[0-9]{1,3}[.]jpg")||addedSeconds<=0)return false;
        try{
            java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",java.util.Locale.ROOT);
            f.setLenient(false);
            long capture=f.parse(name.substring(4,19)).getTime()/1000L;
            return Math.abs(addedSeconds-capture)<=300L;
        }catch(java.text.ParseException|RuntimeException e){return false;}
    }
    static final String VIDEO_PATH="Movies/Camera/";
    static boolean videoEligible(String owner,String path,long generation,long baseline,boolean pending,boolean trashed,String mime,String name,long addedSeconds,long durationMs){
        if(!(owner==null||owner.isEmpty()||OWNER.equals(owner)||"com.rokid.os.sprite.record".equals(owner))||
            !VIDEO_PATH.equals(path)||generation<=baseline||pending||trashed||!"video/mp4".equals(mime)||
            name==null||!name.matches("vid-[0-9]{8}-[0-9]{6}-[0-9a-fA-F]{2}[.]mp4")||addedSeconds<=0||durationMs<=0)return false;
        try{
            java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",java.util.Locale.ROOT);
            f.setLenient(false);long start=f.parse(name.substring(4,19)).getTime()/1000L;
            long delta=addedSeconds-start;
            return delta>=-60&&delta<=durationMs/1000L+300L;
        }catch(java.text.ParseException|RuntimeException e){return false;}
    }
    static String id(String version,String owner,String path,long generation,long rowId){
        return UUID.nameUUIDFromBytes((version+"\n"+owner+"\n"+path+"\n"+generation+"\n"+rowId).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
