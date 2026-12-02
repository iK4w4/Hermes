package com.ik4w4.hermes;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;

/**
 * The sky wheel's drawing: ONE element in the GUI render pipeline
 * (the shape vanilla's own elements use), built from sector strips
 * — a disc, a highlight wedge, two rings, four separators, the
 * centre disc. No icons and no text in here: the segment names are
 * drawn as text by the screen, so the wheel reads in words.
 *
 * <p>Angles are screen-space degrees (0 = right, clockwise, y
 * down) — the same convention the screen's hit test uses, so what
 * is drawn and what is tested are one geometry.
 *
 * <p>The vertex buffer has ONE capacity, in vertices, shared by
 * both arrays, and growth is keyed to it. (The first geometry
 * wheel sized its two arrays independently and crashed on first
 * open.) A full wheel frame is ~1,000 vertices against a 2048
 * start. The screen reuses ONE instance across frames (reset per
 * frame): this element is consumed inside the same render pass
 * it is added in, so reuse is safe and the wheel allocates
 * nothing per frame.
 */
public final class HermesWheelRenderState implements GuiElementRenderState {
	private final ScreenRectangle bounds;
	private final Matrix3x2fc pose = new Matrix3x2f(); // identity: vertices are already in GUI coords
	// One capacity, in VERTICES, for both arrays.
	private float[] verts = new float[2048 * 2]; // x, y per vertex
	private int[] colors = new int[2048]; // argb per vertex
	private int vertexCount;

	/** Clear the frame's vertices for reuse (the arrays stay). */
	public void reset() {
		this.vertexCount = 0;
	}

	public HermesWheelRenderState(int x, int y, int width, int height) {
		this.bounds = new ScreenRectangle(x, y, width, height);
	}

	private void vertex(double x, double y, int argb) {
		if (this.vertexCount == this.colors.length) {
			int capacity = this.colors.length * 2;
			float[] biggerVerts = new float[capacity * 2];
			System.arraycopy(this.verts, 0, biggerVerts, 0, this.verts.length);
			this.verts = biggerVerts;
			int[] biggerColors = new int[capacity];
			System.arraycopy(this.colors, 0, biggerColors, 0, this.colors.length);
			this.colors = biggerColors;
		}
		this.verts[this.vertexCount * 2] = (float) x;
		this.verts[this.vertexCount * 2 + 1] = (float) y;
		this.colors[this.vertexCount] = argb;
		this.vertexCount++;
	}

	private void quad(double x1, double y1, double x2, double y2,
			double x3, double y3, double x4, double y4, int argb) {
		vertex(x1, y1, argb);
		vertex(x2, y2, argb);
		vertex(x3, y3, argb);
		vertex(x4, y4, argb);
	}

	/** A ring sector from fromDeg to toDeg (screen degrees, clockwise). */
	public void sector(double cx, double cy, double rInner, double rOuter,
			double fromDeg, double toDeg, double stepDeg, int argb) {
		double prevInnerX = 0.0;
		double prevInnerY = 0.0;
		double prevOuterX = 0.0;
		double prevOuterY = 0.0;
		boolean first = true;
		double emitted = fromDeg;
		for (double a = fromDeg; a <= toDeg + 0.001; a += stepDeg) {
			double ang = Math.min(a, toDeg);
			double rad = Math.toRadians(ang);
			double cos = Math.cos(rad);
			double sin = Math.sin(rad);
			double ix = cx + cos * rInner;
			double iy = cy + sin * rInner;
			double ox = cx + cos * rOuter;
			double oy = cy + sin * rOuter;
			if (!first) {
				quad(prevInnerX, prevInnerY, ix, iy, ox, oy, prevOuterX, prevOuterY, argb);
			}
			prevInnerX = ix;
			prevInnerY = iy;
			prevOuterX = ox;
			prevOuterY = oy;
			first = false;
			emitted = ang;
		}
		if (!first && emitted < toDeg - 1e-9) {
			// Span not an exact multiple of the step: land exactly.
			double rad = Math.toRadians(toDeg);
			double cos = Math.cos(rad);
			double sin = Math.sin(rad);
			quad(prevInnerX, prevInnerY, cx + cos * rInner, cy + sin * rInner,
					cx + cos * rOuter, cy + sin * rOuter, prevOuterX, prevOuterY, argb);
		}
	}

	/** A filled disc: coarser steps than the rings — a disc's edge
	 * is always covered by a ring drawn over it, so the chords
	 * never show, and the vertex count drops by a third. */
	public void disc(double cx, double cy, double r, int argb) {
		sector(cx, cy, 0.0, r, 0.0, 360.0, 10.0, argb);
	}

	@Override
	public void buildVertices(VertexConsumer consumer) {
		for (int i = 0; i < this.vertexCount; i++) {
			consumer.addVertexWith2DPose(this.pose, this.verts[i * 2], this.verts[i * 2 + 1])
					.setColor(this.colors[i]);
		}
	}

	@Override
	public RenderPipeline pipeline() {
		return RenderPipelines.GUI;
	}

	@Override
	public TextureSetup textureSetup() {
		return TextureSetup.noTexture();
	}

	@Override
	public ScreenRectangle scissorArea() {
		return null;
	}

	@Override
	public ScreenRectangle bounds() {
		return this.bounds;
	}
}
