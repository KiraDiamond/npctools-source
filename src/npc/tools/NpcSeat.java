package npc.tools;

import java.util.Locale;

final class NpcSeat {
    private NpcSeat() {}

    enum Surface {
        EXACT(0, 0), BLOCK(0, 1), SLAB(0.25, 0.5), STAIR(0.25, 0.5);

        final double offset;
        final double height;

        Surface(double offset, double height) {
            this.offset = offset;
            this.height = height;
        }

        Surface next() { return values()[(ordinal() + 1) % values().length]; }
        String label() { return title(name()); }

        NpcEdits.Point position(NpcEdits.Point block, Facing facing) {
            return new NpcEdits.Point(block.x() + 0.5 + offset * facing.x,
                    block.y() + height, block.z() + 0.5 + offset * facing.z);
        }
    }

    enum Facing {
        NORTH(0, -1, 180), EAST(1, 0, -90), SOUTH(0, 1, 0), WEST(-1, 0, 90);

        final int x, z, yaw;

        Facing(int x, int z, int yaw) {
            this.x = x;
            this.z = z;
            this.yaw = yaw;
        }

        Facing next() { return values()[(ordinal() + 1) % values().length]; }
        String label() { return title(name()); }

        static Facing fromYaw(double yaw) {
            if (!Double.isFinite(yaw)) return SOUTH;
            return values()[Math.floorMod(2 + Math.round((yaw % 360) / 90), 4)];
        }
    }

    private static String title(String value) {
        return value.substring(0, 1) + value.substring(1).toLowerCase(Locale.ROOT);
    }
}
