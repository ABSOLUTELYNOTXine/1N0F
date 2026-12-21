package net.hecco.subterrous.util;

public final class STMath {
    private STMath() {
    }

    public static double berp(float delta, float start, float end, float easing) {
        return end * Math.pow(Math.sin(Math.PI * delta), Math.max(easing / 10.0, 0.0)) + start;
    }
}
