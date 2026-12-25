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
    static boolean eligible(String owner,String path,String expectedOwner,String expectedPath,long generation,long baseline,boolean pending,boolean trashed,String mime){
        return validSource(expectedOwner,expectedPath)&&expectedOwner.equals(owner)&&expectedPath.equals(path)&&generation>baseline&&!pending&&!trashed&&"image/jpeg".equals(mime);
    }
    static String id(String version,String owner,String path,long generation,long rowId){
        return UUID.nameUUIDFromBytes((version+"\n"+owner+"\n"+path+"\n"+generation+"\n"+rowId).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
