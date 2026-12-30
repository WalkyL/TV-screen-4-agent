package io.nayuki.qrcodegen;

/** Android 4.3(API18) 兼容：java.util.Objects 是 API19，用本类替代 requireNonNull。 */
final class Compat {
    private Compat() {}
    static <T> T nn(T x) {
        if (x == null) throw new NullPointerException();
        return x;
    }
}