package com.x1m.wxantirecall;

/** One locally saved, blocked incoming recall. Pure Java so statistics can be unit-tested. */
public final class RecallRecord {
    public String id = "";
    public String talker = "";
    public String sender = "";
    public int type;
    /** Original text for text messages (type == 1); empty for non-text messages. */
    public String text = "";
    /** Revoke time, epoch milliseconds. */
    public long time;
    public long localId;
    public long serverId;
    public boolean noticeOk;
    public boolean fav;

    public RecallRecord() {
    }

    public static String typeLabel(int type) {
        switch (type) {
            case 1:
                return "\u6587\u672c";
            case 3:
                return "\u56fe\u7247";
            case 34:
                return "\u8bed\u97f3";
            case 43:
                return "\u89c6\u9891";
            case 47:
                return "\u8868\u60c5";
            case 48:
                return "\u4f4d\u7f6e";
            case 49:
                return "\u94fe\u63a5/\u6587\u4ef6";
            case 42:
                return "\u540d\u7247";
            case 10000:
                return "\u7cfb\u7edf\u63d0\u793a";
            case 268445456:
            case 268445458:
            case 285222674:
                return "\u64a4\u56de\u7c7b\u578b";
            default:
                return "\u7c7b\u578b " + type;
        }
    }
}
