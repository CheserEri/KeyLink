package com.keylink;

/** 把 WebView 键盘的按键 id 映射成 HID 用法码。 */
public final class HidKeys {

    private HidKeys() {
    }

    /** 返回 -1 表示不发送（未知键）。 */
    public static int usageOf(String id) {
        if (id == null || id.isEmpty()) {
            return -1;
        }
        if (id.length() == 1) {
            int[] code = Keys.of(id.charAt(0));
            return code == null ? -1 : code[1];
        }
        if (id.length() == 2 && id.charAt(0) == 'f') {
            char c = id.charAt(1);
            if (c >= '1' && c <= '9') {
                return 0x3A + (c - '1');
            }
        }
        if ("f10".equals(id)) {
            return 0x43;
        }
        if ("f11".equals(id)) {
            return 0x44;
        }
        if ("f12".equals(id)) {
            return 0x45;
        }
        switch (id) {
            case "ctrl":
                return 0xE0;
            case "shift":
                return 0xE1;
            case "alt":
                return 0xE2;
            case "win":
                return 0xE3;
            case "caps":
                return 0x39;
            case "esc":
                return Keys.ESC;
            case "enter":
                return Keys.ENTER;
            case "tab":
                return Keys.TAB;
            case "bksp":
                return Keys.BACKSPACE;
            case "space":
                return Keys.SPACE;
            case "del":
                return Keys.DELETE;
            case "ins":
                return 0x49;
            case "home":
                return Keys.HOME;
            case "end":
                return Keys.END;
            case "pgup":
                return 0x4B;
            case "pgdn":
                return 0x4E;
            case "left":
                return Keys.LEFT;
            case "right":
                return Keys.RIGHT;
            case "up":
                return Keys.UP;
            case "down":
                return Keys.DOWN;
            case "prt":
                return 0x46;
            case "scr":
                return 0x47;
            case "pau":
                return 0x48;
            case "menu":
                return 0x65;
            default:
                return -1;
        }
    }
}
