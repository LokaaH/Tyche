package dev.lokaa.tyche.testclock;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.Set;

/**
 * Makes the mod and its test kit read {@link TestClock} wherever they read {@link System}'s clock. Only the constant that
 * names the method's class changes in a class file, so calls and method references follow alike and no code is touched.
 */
public final class ClockAgent implements ClassFileTransformer {

    private static final String MOD = "dev/lokaa/tyche/";
    /** Those that need the real time: the clock itself and what drives it. */
    private static final Set<String> REAL = Set.of(MOD + "testclock/", MOD + "gametest/");
    private static final String CLOCK = "dev/lokaa/tyche/testclock/TestClock";

    public static void premain(String args, Instrumentation instrumentation) {
        instrumentation.addTransformer(new ClockAgent());
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> redefined, ProtectionDomain domain, byte[] file) {
        if (name == null || !name.startsWith(MOD) || REAL.stream().anyMatch(name::startsWith)) return null;
        try {
            return patch(file);
        } catch (IOException | RuntimeException e) {
            // Thrown from here it would be swallowed, and the class would quietly keep the real clock.
            System.err.println("ClockAgent can't read " + name + ": " + e);
            Runtime.getRuntime().halt(1);
            return null;
        }
    }

    /** The class file with its clock swapped, or null when it reads none. */
    static byte[] patch(byte[] file) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(file));
        in.skipBytes(8); // magic and version
        int count = in.readUnsignedShort();
        int[] at = new int[count], tag = new int[count];
        String[] text = new String[count];
        for (int i = 1; i < count; i++) {
            at[i] = file.length - in.available();
            tag[i] = in.readUnsignedByte();
            switch (tag[i]) {
                case 1 -> text[i] = in.readUTF();
                case 7, 8, 16, 19, 20 -> in.skipBytes(2);
                case 15 -> in.skipBytes(3);
                case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipBytes(4);
                case 5, 6 -> {
                    in.skipBytes(8);
                    i++; // a long and a double take two places
                }
                default -> throw new IOException("unknown constant " + tag[i]);
            }
        }
        int end = file.length - in.available();

        byte[] out = file.clone();
        boolean found = false;
        for (int i = 1; i < count; i++) {
            if (tag[i] != 10) continue;
            String owner = text[u2(file, at[u2(file, at[i] + 1)] + 1)];
            String method = text[u2(file, at[u2(file, at[i] + 3)] + 1)];
            if (!owner.equals("java/lang/System") || !method.equals("currentTimeMillis") && !method.equals("nanoTime")) continue;
            found = true;
            // The new class constant comes after its name, both at the end.
            out[at[i] + 1] = (byte) (count + 1 >> 8);
            out[at[i] + 2] = (byte) (count + 1);
        }
        if (!found) return null;

        ByteArrayOutputStream bytes = new ByteArrayOutputStream(file.length + 64);
        DataOutputStream data = new DataOutputStream(bytes);
        data.write(out, 0, 8);
        data.writeShort(count + 2);
        data.write(out, 10, end - 10);
        data.writeByte(1);
        data.writeUTF(CLOCK);
        data.writeByte(7);
        data.writeShort(count);
        data.write(Arrays.copyOfRange(out, end, out.length));
        return bytes.toByteArray();
    }

    private static int u2(byte[] b, int at) {
        return (b[at] & 0xff) << 8 | b[at + 1] & 0xff;
    }
}
