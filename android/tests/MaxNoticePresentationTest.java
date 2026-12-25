package com.lee.rokidos;
public final class MaxNoticePresentationTest {
    private static void check(boolean value,String what){if(!value)throw new AssertionError(what);}
    public static void main(String[] args){
        MaxNoticePresentation p=new MaxNoticePresentation();
        check(!p.hideHome(),"normal home");p.show();check(p.hideHome(),"awake notification only");
        p.dismissAfterDisplay();check(!p.hideHome(),"awake display returns to previous page");
        check(p.beginOwnWake()&&p.pendingWake()&&p.hideHome(),"no home before wake");
        check(!p.beginOwnWake(),"no duplicate wake");p.show();check(p.hideHome()&&!p.pendingWake(),"wake notice only");
        p.dismissAfterDisplay();check(p.hideHome(),"screen stays blank after notification");
        p.show();p.dismissAfterDisplay();check(p.hideHome(),"subsequent wake-session notification still blanks home");
        p.cancel();check(!p.hideHome(),"explicit interaction / screen-off restores home");
        check(p.beginOwnWake(),"rearm after cancellation");p.dismissAfterDisplay();check(p.hideHome(),"unsuccessful wake display stays blank until reset");
        p.cancel();check(!p.hideHome(),"wake failure or lifecycle cancellation restores presentation");
        System.out.println("PASS: awake notification isolated, prewake home suppression, eight-second dismissal policy, repeat delivery, explicit restore");
    }
}
