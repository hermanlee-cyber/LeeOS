package com.lee.rokidos;
import android.content.Context;
import android.util.AtomicFile;
import java.io.*;

/** Android sandbox adapter; isolated mock filename, no exported components, only synthetic state. */
public final class AndroidMaxHudCheckpoint implements MaxHudReceiver.Store {
    private final AtomicFile file;
    public AndroidMaxHudCheckpoint(Context context){
        file=new AtomicFile(new File(context.getFilesDir(),"max-local-v1.bin"));
    }
    @Override public synchronized byte[] read() throws IOException {
        try{return file.readFully();}catch(FileNotFoundException e){if(file.getBaseFile().exists())throw e;return null;}
    }
    @Override public synchronized void write(byte[] value) throws IOException {
        FileOutputStream out=null;
        try{out=file.startWrite();out.write(value);file.finishWrite(out);out=null;if(!java.util.Arrays.equals(file.readFully(),value))throw new IOException("checkpoint verification failed");}
        finally{if(out!=null)file.failWrite(out);}
    }
}
