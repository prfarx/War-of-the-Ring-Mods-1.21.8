package dev.reinforcedclaims.util;

import dev.reinforcedclaims.mixin.ClientConnectionAccessor;
import dev.reinforcedclaims.mixin.EntityIdAccessor;
import dev.reinforcedclaims.mixin.NetworkHandlerAccessor;
import io.netty.channel.Channel;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtFloat;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.handler.PacketBundleHandler;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BundleS2CPacket;
import net.minecraft.network.packet.s2c.play.EntitiesDestroyS2CPacket;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityTrackerUpdateS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Text display entities sent to exactly one client, never added to the world — who sees one is
 * decided by who gets the spawn packet. Each carries a single space, so the only thing it ever draws
 * is the flat coloured rectangle behind it, scaled and turned into one face of a wireframe line.
 * A face takes an arbitrary colour and can be told to draw through terrain, neither of which a block
 * display offers. Nothing about a face depends on the viewer's position, which is what lets
 * {@link ProtectionView} diff a redraw. Tracked data depends only on a face's shape and colour, so
 * it's built once per style rather than per display. Ids come from the vanilla counter
 * ({@link EntityIdAccessor}) and never collide with a real entity's.
 */
public final class Displays {

    /** Multiplier on the client's entity render distance. */
    private static final float VIEW_RANGE = 4.0f;

    /** High half of every display's UUID, so ours are distinguishable and collision-free among themselves. */
    private static final long UUID_SALT = 0x7461_6B65_6177_6179L;

    // --- background geometry --------------------------------------------------------------------
    //
    // The client draws a one-line text display's background as a rectangle spanning font pixel -1 to
    // 9 vertically and -1 to the text's own width horizontally, all at the renderer's 0.025 scale —
    // and it sits off to one side of the display rather than centred on it. These are that rectangle
    // before the entity's own transformation touches it.

    /** Ten font pixels: the rectangle's height, whatever the text says. This axis carries a line's length. */
    private static final float QUAD_HEIGHT = 0.25f;

    /**
     * Five font pixels: a space's four-pixel advance plus the one of left padding. This axis only
     * ever carries a line's thickness, so a resource pack that measures a space differently draws
     * slightly thinner or fatter lines and changes nothing else.
     */
    private static final float QUAD_WIDTH = 0.125f;

    /** Where the rectangle's centre sits relative to the display, in that same unscaled space. */
    private static final float QUAD_CENTER_X = 0.0125f;
    private static final float QUAD_CENTER_Y = 0.125f;

    /** Everything about a face that reaches the client as tracked data rather than as packet fields. */
    private record Style(Wireframe.Axis length, Wireframe.Axis thickness, boolean flipped,
                         float span, float width, int color, boolean seeThrough) {
    }

    /**
     * Styles held at once. The key carries {@code span}, which takes a fresh value for every merged
     * run length a viewer has ever seen, so this set has no natural ceiling — without a bound a
     * long-running server accretes entries for the life of the process. Evicting the least recently
     * used one costs a single prototype rebuild if it is ever wanted again.
     */
    private static final int MAX_STYLES = 4096;

    private static final Map<Style, List<DataTracker.SerializedEntry<?>>> TRACKED =
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Style, List<DataTracker.SerializedEntry<?>>> eldest) {
                    return size() > MAX_STYLES;
                }
            };

    private Displays() {
    }

    /** A network id no real entity will be given. */
    public static int nextId() {
        return EntityIdAccessor.reinforcedclaims$currentId().incrementAndGet();
    }

    /** Drops the style cache, e.g. on server stop. */
    public static void clear() {
        TRACKED.clear();
    }

    // --- delivery -------------------------------------------------------------------------------

    /** Packets per bundle, leaving room for delimiters, under {@link PacketBundleHandler#MAX_PACKETS}. */
    private static final int BUNDLE_LIMIT = PacketBundleHandler.MAX_PACKETS - 2;

    /** Sends a redraw as bundles, so the client applies each one in a single frame. Split when too big for one. */
    public static void sendBundled(ServerPlayerEntity viewer, List<Packet<? super ClientPlayPacketListener>> packets) {
        for (int from = 0; from < packets.size(); from += BUNDLE_LIMIT) {
            int to = Math.min(from + BUNDLE_LIMIT, packets.size());
            viewer.networkHandler.sendPacket(new BundleS2CPacket(packets.subList(from, to)));
        }
    }

    /** The packet that removes these displays from a client. */
    public static Packet<? super ClientPlayPacketListener> destroyPacket(int[] ids) {
        return new EntitiesDestroyS2CPacket(ids);
    }

    /**
     * Queues one face of a line: a rectangle {@code span} blocks along {@code length} and
     * {@code width} blocks along {@code thickness}, facing whichever axis is left. Position is the
     * rectangle's centre.
     *
     * @param flipped   turns it to face the other way down that axis; it is culled from behind, so a
     *                  face is only ever seen from one side and a plane takes one of each
     * @param seeThrough whether it draws through terrain rather than being hidden by it
     * @return false if the display type didn't resolve, so the caller shouldn't record the id
     */
    public static boolean addQuad(List<Packet<? super ClientPlayPacketListener>> into,
                                  ServerWorld world, int id,
                                  double x, double y, double z,
                                  Wireframe.Axis length, Wireframe.Axis thickness, boolean flipped,
                                  float span, float width, int color, boolean seeThrough) {
        List<DataTracker.SerializedEntry<?>> data =
                trackedData(world, length, thickness, flipped, span, width, color, seeThrough);
        if (data == null) {
            return false;
        }
        into.add(new EntitySpawnS2CPacket(
                id, new UUID(UUID_SALT, id),
                x, y, z,
                0f, 0f,
                EntityType.TEXT_DISPLAY, 0, Vec3d.ZERO, 0f));
        into.add(new EntityTrackerUpdateS2CPacket(id, data));
        return true;
    }

    /** Whether this client is keeping up with what it's already been sent, per Netty's outbound buffer. */
    public static boolean keepingUp(ServerPlayerEntity viewer) {
        ClientConnection connection = ((NetworkHandlerAccessor) viewer.networkHandler).reinforcedclaims$connection();
        Channel channel = ((ClientConnectionAccessor) connection).reinforcedclaims$channel();
        return channel == null || channel.isWritable();
    }

    // --- tracked data ---------------------------------------------------------------------------

    /** The tracked-data entries for one style, built once. Position travels in the spawn packet instead. */
    private static List<DataTracker.SerializedEntry<?>> trackedData(ServerWorld world,
                                                                    Wireframe.Axis length, Wireframe.Axis thickness,
                                                                    boolean flipped, float span, float width,
                                                                    int color, boolean seeThrough) {
        Style style = new Style(length, thickness, flipped, span, width, color, seeThrough);
        List<DataTracker.SerializedEntry<?>> cached = TRACKED.get(style);
        if (cached != null) {
            return cached;
        }
        Entity prototype = build(world, nbt(length, thickness, flipped, span, width, color, seeThrough));
        if (prototype == null) {
            return null;
        }
        List<DataTracker.SerializedEntry<?>> data = prototype.getDataTracker().getChangedEntries();
        TRACKED.put(style, data);
        return data;
    }

    // --- nbt ------------------------------------------------------------------------------------

    /**
     * A prototype face's NBT; position stays at the origin since only the tracked-data fields matter.
     * The text is a single space: it has no glyph, so the background rectangle is all that is drawn.
     */
    private static NbtCompound nbt(Wireframe.Axis length, Wireframe.Axis thickness, boolean flipped,
                                   float span, float width, int color, boolean seeThrough) {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("id", "minecraft:text_display");
        nbt.put("Pos", doubles(0.0, 0.0, 0.0));
        nbt.put("Rotation", floats(0.0f, 0.0f));
        nbt.putFloat("view_range", VIEW_RANGE);
        nbt.putFloat("width", 0.0f);
        nbt.putFloat("height", 0.0f);
        nbt.putString("text", " ");
        nbt.putInt("background", color);
        nbt.putBoolean("default_background", false);
        nbt.putBoolean("see_through", seeThrough);
        nbt.putBoolean("shadow", false);
        NbtCompound brightness = new NbtCompound();
        brightness.putInt("block", 15);
        brightness.putInt("sky", 15);
        nbt.put("brightness", brightness);
        nbt.put("transformation", transformation(length, thickness, flipped, span, width));
        return nbt;
    }

    /**
     * Scales the background rectangle to the line's span and thickness, turns it to face the right
     * way, and pulls its centre back onto the display's own position. Minecraft composes these as
     * translation × left rotation × scale × right rotation, so the scale is still in the rectangle's
     * own axes while the translation is already in the world's.
     */
    private static NbtCompound transformation(Wireframe.Axis length, Wireframe.Axis thickness,
                                              boolean flipped, float span, float width) {
        float scaleX = width / QUAD_WIDTH;
        float scaleY = span / QUAD_HEIGHT;
        Quaternionf rotation = orientation(length, thickness, flipped);
        Vector3f offset = new Vector3f(QUAD_CENTER_X * scaleX, QUAD_CENTER_Y * scaleY, 0.0f)
                .rotate(rotation)
                .negate();
        NbtCompound t = new NbtCompound();
        t.put("translation", floats(offset.x, offset.y, offset.z));
        t.put("scale", floats(scaleX, scaleY, 1.0f));
        t.put("left_rotation", floats(rotation.x, rotation.y, rotation.z, rotation.w));
        t.put("right_rotation", floats(0.0f, 0.0f, 0.0f, 1.0f));
        return t;
    }

    /**
     * The rotation taking the rectangle's own axes onto the world's: its height onto {@code length},
     * its width onto {@code thickness}, and its face onto whichever axis is left. Flipping turns it
     * half a revolution about {@code length}, which points its face the other way and leaves it in
     * the same plane. Built as a basis rather than by hand so all twelve pairings come out
     * right-handed by construction — negating two of the three columns leaves the determinant alone.
     */
    private static Quaternionf orientation(Wireframe.Axis length, Wireframe.Axis thickness, boolean flipped) {
        Vector3f up = unit(length);
        Vector3f right = unit(thickness);
        Vector3f normal = new Vector3f(right).cross(up);
        if (flipped) {
            right.negate();
            normal.negate();
        }
        Matrix3f basis = new Matrix3f().setColumn(0, right).setColumn(1, up).setColumn(2, normal);
        return new Quaternionf().setFromNormalized(basis);
    }

    private static Vector3f unit(Wireframe.Axis axis) {
        return switch (axis) {
            case X -> new Vector3f(1.0f, 0.0f, 0.0f);
            case Y -> new Vector3f(0.0f, 1.0f, 0.0f);
            case Z -> new Vector3f(0.0f, 0.0f, 1.0f);
        };
    }

    /** Null when the entity type id doesn't resolve. */
    private static Entity build(ServerWorld world, NbtCompound nbt) {
        return EntityType.loadEntityWithPassengers(nbt, world, SpawnReason.COMMAND, entity -> entity);
    }

    private static NbtList doubles(double... values) {
        NbtList list = new NbtList();
        for (double value : values) {
            list.add(NbtDouble.of(value));
        }
        return list;
    }

    private static NbtList floats(float... values) {
        NbtList list = new NbtList();
        for (float value : values) {
            list.add(NbtFloat.of(value));
        }
        return list;
    }
}
