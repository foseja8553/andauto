package com.torquescope;

/** Standard Mode 01 only. Prefer accelerator position over throttle position. */
final class Pids {
    static final int[] INPUTS = {0x49, 0x4a, 0x4b, 0x5a, 0x11};

    static boolean isInput(int pid) {
        for (int input : INPUTS) if (pid == input) return true;
        return false;
    }

    static String request(int pid) {
        switch (pid) {
            case 0xa4: return "01A4";
            case 0x0b: return "010B";
            case 0x33: return "0133";
            case 0x0c: return "010C";
            case 0x0d: return "010D";
            case 0x49: return "0149";
            case 0x4a: return "014A";
            case 0x4b: return "014B";
            case 0x5a: return "015A";
            case 0x11: return "0111";
            default: throw new IllegalArgumentException("Unsupported PID");
        }
    }
}
