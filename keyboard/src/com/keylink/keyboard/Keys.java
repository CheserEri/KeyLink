package com.keylink.keyboard;

import java.util.HashMap;
import java.util.Map;

/** HID 用法码表（US 布局）。 */
public final class Keys {

    public static final int MOD_CTRL = 0x01;
    public static final int MOD_SHIFT = 0x02;
    public static final int MOD_ALT = 0x04;
    public static final int MOD_WIN = 0x08;

    public static final int ENTER = 0x28;
    public static final int ESC = 0x29;
    public static final int BACKSPACE = 0x2A;
    public static final int TAB = 0x2B;
    public static final int SPACE = 0x2C;

    public static final int RIGHT = 0x4F;
    public static final int LEFT = 0x50;
    public static final int DOWN = 0x51;
    public static final int UP = 0x52;
    public static final int HOME = 0x4A;
    public static final int END = 0x4D;
    public static final int DELETE = 0x4C;

    private static final Map<Character, int[]> MAP = new HashMap<Character, int[]>();

    static {
        String lower = "abcdefghijklmnopqrstuvwxyz";
        for (int i = 0; i < lower.length(); i++) {
            MAP.put(lower.charAt(i), new int[]{0, 0x04 + i});
        }
        for (int i = 1; i <= 9; i++) {
            MAP.put((char) ('0' + i), new int[]{0, 0x1D + i});
        }
        MAP.put('0', new int[]{0, 0x27});
        MAP.put(' ', new int[]{0, SPACE});
        MAP.put('-', new int[]{0, 0x2D});
        MAP.put('=', new int[]{0, 0x2E});
        MAP.put('[', new int[]{0, 0x2F});
        MAP.put(']', new int[]{0, 0x30});
        MAP.put('\\', new int[]{0, 0x31});
        MAP.put(';', new int[]{0, 0x33});
        MAP.put('\'', new int[]{0, 0x34});
        MAP.put('`', new int[]{0, 0x35});
        MAP.put(',', new int[]{0, 0x36});
        MAP.put('.', new int[]{0, 0x37});
        MAP.put('/', new int[]{0, 0x38});

        MAP.put('!', new int[]{MOD_SHIFT, 0x1E});
        MAP.put('@', new int[]{MOD_SHIFT, 0x1F});
        MAP.put('#', new int[]{MOD_SHIFT, 0x20});
        MAP.put('$', new int[]{MOD_SHIFT, 0x21});
        MAP.put('%', new int[]{MOD_SHIFT, 0x22});
        MAP.put('^', new int[]{MOD_SHIFT, 0x23});
        MAP.put('&', new int[]{MOD_SHIFT, 0x24});
        MAP.put('*', new int[]{MOD_SHIFT, 0x25});
        MAP.put('(', new int[]{MOD_SHIFT, 0x26});
        MAP.put(')', new int[]{MOD_SHIFT, 0x27});
        MAP.put('_', new int[]{MOD_SHIFT, 0x2D});
        MAP.put('+', new int[]{MOD_SHIFT, 0x2E});
        MAP.put('{', new int[]{MOD_SHIFT, 0x2F});
        MAP.put('}', new int[]{MOD_SHIFT, 0x30});
        MAP.put('|', new int[]{MOD_SHIFT, 0x31});
        MAP.put(':', new int[]{MOD_SHIFT, 0x33});
        MAP.put('"', new int[]{MOD_SHIFT, 0x34});
        MAP.put('~', new int[]{MOD_SHIFT, 0x35});
        MAP.put('<', new int[]{MOD_SHIFT, 0x36});
        MAP.put('>', new int[]{MOD_SHIFT, 0x37});
        MAP.put('?', new int[]{MOD_SHIFT, 0x38});
    }

    private Keys() {
    }

    /** 返回 {需要的修饰位, 用法码}，未知字符返回 null。 */
    public static int[] of(char c) {
        if (c >= 'A' && c <= 'Z') {
            return new int[]{MOD_SHIFT, 0x04 + (c - 'A')};
        }
        return MAP.get(c);
    }
}
