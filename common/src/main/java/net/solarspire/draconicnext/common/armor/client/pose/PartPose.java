package net.solarspire.draconicnext.common.armor.client.pose;

import org.joml.Matrix4fc;
import java.util.List;

/**
 * Where a limb is drawn. A limb that bends has several segments (upper arm and forearm, thigh and shin).
 * <p>
 * Each segment matrix maps the space of the resting vanilla part (in blocks, from the pivot of the part, y down) to the
 * space the armor layer draws in. At rest every segment has the same matrix, the pose stack of the layer followed by
 * the root and the part of the vanilla model.
 *
 * @param segments one matrix per segment, from the one at the pivot of the part outwards
 * @param joints   where each further segment starts along {@code axis}, ascending, in blocks from the pivot of the part;
 *                 one less than there are segments
 * @param axis     the axis the limb is divided along: 0 for x, 1 for y (arms and legs), 2 for z
 */
public record PartPose(List<Matrix4fc> segments, List<Float> joints, int axis) {
    public PartPose {
        segments = List.copyOf(segments);
        joints = List.copyOf(joints);
        if (segments.size() != joints.size() + 1) throw new IllegalArgumentException(segments.size() + " segments need " + (segments.size() - 1) + " joints, not " + joints.size());
        if (axis < 0 || axis > 2) throw new IllegalArgumentException("Axis " + axis);
        for (int i = 1; i < joints.size(); i++) if (!(joints.get(i) > joints.get(i - 1))) throw new IllegalArgumentException("Joints must ascend: " + joints);
    }
    /** A limb that does not bend. */
    public static PartPose rigid(Matrix4fc pose) { return new PartPose(List.of(pose), List.of(), 1); }
}
