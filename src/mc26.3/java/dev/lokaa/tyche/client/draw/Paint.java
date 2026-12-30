package dev.lokaa.tyche.client.draw;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;

/**
 * The mod's own shaders, and what each gets for a corner of what it draws. Minecraft moved the classes for this to another package in
 * 26.3, so there is one of these files for each version, with nothing else different between them.
 */
enum Paint {
    SHAPE(builder("shape", "shape", RenderPipelines.GUI_SNIPPET, format().addAttribute(DefaultVertexFormat.LINE_WIDTH_SEMANTIC_NAME, GpuFormat.R32_FLOAT))),
    LETTERS(letters("letters")),
    /** For what already has colours of its own in the game's font. */
    COLORED_LETTERS(letters("colored_letters").withShaderDefine("COLORED"));

    /** Below 1 makes strokes stronger. */
    private static final float WEIGHT = 0.84f;

    private final RenderPipeline pipeline;

    Paint(RenderPipeline.Builder builder) {
        pipeline = RenderPipelines.register(builder.build());
    }

    /** Has the game know the shaders before it loads them all. */
    static void register() {
    }

    private static VertexFormat.Builder format() {
        return VertexFormat.builder(0)
                .addAttribute(DefaultVertexFormat.POSITION_SEMANTIC_NAME, GpuFormat.RGB32_FLOAT)
                .addAttribute(DefaultVertexFormat.COLOR_SEMANTIC_NAME, GpuFormat.RGBA8_UNORM)
                .addAttribute(DefaultVertexFormat.UV0_SEMANTIC_NAME, GpuFormat.RG32_FLOAT)
                .addAttribute(DefaultVertexFormat.UV1_SEMANTIC_NAME, GpuFormat.RG16_SINT)
                .addAttribute(DefaultVertexFormat.UV2_SEMANTIC_NAME, GpuFormat.RG16_SINT);
    }

    private static RenderPipeline.Builder letters(String name) {
        return builder(name, "letters", RenderPipelines.GUI_TEXT_SNIPPET, format()).withShaderDefine("WEIGHT", WEIGHT);
    }

    private static RenderPipeline.Builder builder(String name, String file, RenderPipeline.Snippet base, VertexFormat.Builder format) {
        Identifier shader = Identifier.fromNamespaceAndPath("tyche", "core/" + file);
        return RenderPipeline.builder(base)
                .withLocation(Identifier.fromNamespaceAndPath("tyche", "pipeline/" + name))
                .withVertexShader(shader)
                .withFragmentShader(shader)
                .withVertexBinding(0, format.build());
    }

    /** Something that is drawn with one of these. */
    interface Element extends GuiElementRenderState {
        Paint paint();

        @Override
        default RenderPipeline pipeline() {
            return paint().pipeline;
        }
    }

    /** A texture of the game that has letters in it. */
    record Texture(GpuTextureView view) {
        static Texture of(TextRenderable letter) {
            return new Texture(letter.textureView());
        }

        /** Whether the game has loaded its resources again since. */
        boolean gone() {
            return view.isClosed();
        }

        TextureSetup setup() {
            return TextureSetup.singleTexture(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        }
    }
}
