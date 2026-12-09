package dev.lumenmc.backpacks.client;

/** Geometry of the tool belt wheel: sector 0 at the top, going clockwise. Pure arithmetic, unit tested. */
public final class RadialWheel {
    private RadialWheel() {}

    /** The sector under the cursor at offset (dx, dy) from the centre (y grows downwards), or -1 inside the dead zone. */
    public static int sectorAt(double dx, double dy, int count, double deadRadius) {
        if (count <= 0 || dx * dx + dy * dy < deadRadius * deadRadius) return -1;
        double angle = Math.toDegrees(Math.atan2(dx, -dy)); // 0 = up, 90 = right
        if (angle < 0) angle += 360;
        double size = 360.0 / count;
        return (int) (((angle + size / 2) % 360) / size);
    }

    /** Centre of a sector at the given radius, as an offset from the wheel centre. */
    public static int[] centerOf(int sector, int count, double radius) {
        double a = Math.toRadians(sector * 360.0 / count);
        return new int[]{(int) Math.round(Math.sin(a) * radius), (int) Math.round(-Math.cos(a) * radius)};
    }
}
