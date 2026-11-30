package com.dailyactivity.identity.application;

import java.security.SecureRandom;

public final class CustomerCodeGenerator {
    public static final int MAX_ALLOCATION_ATTEMPTS = 100;
    private static final char[] CODE_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int CODE_LENGTH = 3;

    private CustomerCodeGenerator() {
    }

    public static String next() {
        char[] code = new char[CODE_LENGTH];
        for (int i = 0; i < code.length; i++) code[i] = CODE_CHARS[RANDOM.nextInt(CODE_CHARS.length)];
        return new String(code);
    }
}
