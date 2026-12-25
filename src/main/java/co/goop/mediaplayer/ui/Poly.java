package co.goop.mediaplayer.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.Arrays;

/**
 * Any number of coloured quads at fractional positions, drawn as one element: for the curves,
 * angled bars and sparks that rectangles on whole pixels cannot make.
 */
public final class Poly {
    private float[] xy = new float[256];
    private int[] colour = new int[128];
    private int points;

    private void point(float x, float y, int c) {
        if (points * 2 + 2 > xy.length) xy = Arrays.copyOf(xy, xy.length * 2);
        if (points + 1 > colour.length) colour = Arrays.copyOf(colour, colour.length * 2);
        xy[points * 2] = x;
        xy[points * 2 + 1] = y;
        colour[points++] = Draw.faded(c);
    }

    public void quad(float ax, float ay, int ac, float bx, float by, int bc,
                     float cx, float cy, int cc, float dx, float dy, int dc) {
        // The GUI pipeline culls back faces, so every quad is turned the same way round.
        float cross = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        if (cross == 0) cross = (cx - ax) * (dy - ay) - (cy - ay) * (dx - ax);
        if (cross > 0) {
            point(dx, dy, dc); point(cx, cy, cc); point(bx, by, bc); point(ax, ay, ac);
        } else {
            point(ax, ay, ac); point(bx, by, bc); point(cx, cy, cc); point(dx, dy, dc);
        }
    }

    /** A straight bar between two points, soft along both sides. */
    public void bar(float x0, float y0, int c0, float x1, float y1, int c1, float thick) {
        ribbon(new float[]{x0, x1}, new float[]{y0, y1}, new int[]{c0, c1}, thick);
    }

    public void dot(float x, float y, float r, int c) {
        quad(x - r, y - r, c, x + r, y - r, c, x + r, y + r, c, x - r, y + r, c);
    }

    /** A line through the points, soft along both sides. */
    public void ribbon(float[] xs, float[] ys, int[] cs, float thick) {
        int n = xs.length;
        float half = thick / 2, soft = .5f;
        float[] nx = new float[n], ny = new float[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            float dx = xs[b] - xs[a], dy = ys[b] - ys[a], l = (float) Math.sqrt(dx * dx + dy * dy);
            nx[i] = l < 1e-4f ? 0 : -dy / l;
            ny[i] = l < 1e-4f ? 1 : dx / l;
        }
        float[] at = {-half - soft, -half, half, half + soft};
        for (int i = 0; i + 1 < n; i++) {
            for (int k = 0; k < 3; k++) {
                int ia = k == 0 ? cs[i] & 0xFFFFFF : cs[i], ib = k == 2 ? cs[i] & 0xFFFFFF : cs[i];
                int ja = k == 0 ? cs[i + 1] & 0xFFFFFF : cs[i + 1], jb = k == 2 ? cs[i + 1] & 0xFFFFFF : cs[i + 1];
                quad(xs[i] + nx[i] * at[k], ys[i] + ny[i] * at[k], ia,
                        xs[i] + nx[i] * at[k + 1], ys[i] + ny[i] * at[k + 1], ib,
                        xs[i + 1] + nx[i + 1] * at[k + 1], ys[i + 1] + ny[i + 1] * at[k + 1], jb,
                        xs[i + 1] + nx[i + 1] * at[k], ys[i + 1] + ny[i + 1] * at[k], ja);
            }
        }
    }

    public void submit(GuiGraphicsExtractor g) {
        if (points == 0) return;
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < points; i++) {
            x0 = Math.min(x0, xy[i * 2]); x1 = Math.max(x1, xy[i * 2]);
            y0 = Math.min(y0, xy[i * 2 + 1]); y1 = Math.max(y1, xy[i * 2 + 1]);
        }
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        int left = (int) Math.floor(x0), top = (int) Math.floor(y0);
        ScreenRectangle bounds = new ScreenRectangle(left, top, (int) Math.ceil(x1) - left + 1, (int) Math.ceil(y1) - top + 1)
                .transformMaxBounds(pose);
        ScreenRectangle scissor = g.scissorStack.peek();
        if (scissor != null) bounds = bounds.intersection(scissor);
        if (bounds == null) return;
        g.guiRenderState.addGuiElement(new State(pose, Arrays.copyOf(xy, points * 2), Arrays.copyOf(colour, points), scissor, bounds));
    }

    private record State(Matrix3x2fc pose, float[] xy, int[] colour, ScreenRectangle scissorArea, ScreenRectangle bounds)
            implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public void buildVertices(VertexConsumer out) {
            for (int i = 0; i < colour.length; i++) out.addVertexWith2DPose(pose, xy[i * 2], xy[i * 2 + 1]).setColor(colour[i]);
        }
    }
}
