package com.lee.rokidos;
import java.util.ArrayList;
import java.util.List;
/** Display-only pages from measured line endings. No message routing or persistence. */
final class MaxNoticePager {
    static final int LINES=4;
    private final List<String> pages=new ArrayList<>();
    private int index;
    void clear(){pages.clear();index=0;}
    void set(String text,int[] lineEnds){
        clear();
        int from=0;
        for(int i=0;i<lineEnds.length;i+=LINES){
            int end=lineEnds[Math.min(i+LINES,lineEnds.length)-1];
            if(end<from||end>text.length())throw new IllegalArgumentException("line boundary");
            if(end==from)continue;
            // A trailing newline would otherwise allocate an empty fifth line at a page boundary.
            int displayEnd=end;
            if(displayEnd>from&&text.charAt(displayEnd-1)=='\n'){displayEnd--;if(displayEnd>from&&text.charAt(displayEnd-1)=='\r')displayEnd--;}
            pages.add(text.substring(from,displayEnd));from=end;
        }
        if(from<text.length())pages.add(text.substring(from));
        if(pages.isEmpty())pages.add("");
    }
    boolean move(int direction){
        int n=Math.max(0,Math.min(pages.size()-1,index+(direction>0?1:-1)));
        boolean changed=n!=index;index=n;return changed;
    }
    String current(){return pages.isEmpty()?"":pages.get(index);}
    int size(){return pages.size();}
}
