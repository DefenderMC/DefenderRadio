package smp.defender.radio;

import java.util.Random;

/** Turns clean 48 kHz mono speech into walkie-talkie sound. One instance per speaker. */
final class RadioEffect {
    private static final double RATE = 48000;
    private final Random random;
    private final double stutter, crackle, tone;
    private final double[] high = coefficients(true, 280), low = coefficients(false, 3600);
    private final double[] highState = new double[4], lowState = new double[4];
    private int untilCut, cutLeft;
    private double gain = 1, level;

    RadioEffect(double stutter, double crackle, double tone, long seed) {
        this.stutter = clamp(stutter); this.crackle = clamp(crackle); this.tone = clamp(tone);
        random = new Random(seed);
        scheduleCut();
    }

    static double clamp(double v) { return Math.max(0, Math.min(1, v)); }

    private void scheduleCut() {
        double gap = 0.5 + (1 - stutter) * 3.0;
        untilCut = (int) (RATE * gap * (0.5 + random.nextDouble()));
    }

    short[] process(short[] in) {
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            double x = in[i] / 32768.0;
            double filtered = filter(low, lowState, filter(high, highState, x));
            double radio = Math.tanh(filtered * 2.2) * 0.75;
            double y = x * (1 - tone) + radio * tone;
            level = Math.max(Math.abs(x), level * 0.99995);
            if (stutter > 0) {
                if (cutLeft > 0) { if (--cutLeft == 0) scheduleCut(); }
                else if (--untilCut <= 0) cutLeft = (int) (RATE * (0.03 + random.nextDouble() * 0.06));
            }
            gain += ((cutLeft > 0 ? 0.08 : 1) - gain) * 0.01;
            y *= gain;
            if (level > 0.01) {
                y += random.nextGaussian() * 0.012 * crackle * (cutLeft > 0 ? 2.5 : 1);
                if (random.nextDouble() < 0.00012 * crackle) y += (random.nextBoolean() ? 1 : -1) * 0.22 * crackle;
            }
            out[i] = (short) Math.round(Math.max(-1, Math.min(0.9999, y)) * 32767);
        }
        return out;
    }

    private static double[] coefficients(boolean highPass, double freq) {
        double w = 2 * Math.PI * freq / RATE, cos = Math.cos(w), alpha = Math.sin(w) / 1.4142, a0 = 1 + alpha;
        double b = highPass ? (1 + cos) / 2 : (1 - cos) / 2;
        return new double[]{b / a0, (highPass ? -2 : 2) * b / a0, b / a0, -2 * cos / a0, (1 - alpha) / a0};
    }

    private static double filter(double[] c, double[] s, double x) {
        double y = c[0] * x + c[1] * s[0] + c[2] * s[1] - c[3] * s[2] - c[4] * s[3];
        s[1] = s[0]; s[0] = x; s[3] = s[2]; s[2] = y;
        return y;
    }
}
