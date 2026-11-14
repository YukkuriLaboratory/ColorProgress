package net.yukulab.colorprogress;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.fabricmc.loader.api.FabricLoader;

/** Unlike Minecraft Screenshot, these test PNGs retain target alpha rather than forcing it to 255. */
public final class GuiMetadataReadback {
	public static volatile boolean requested;
	public static String label;
	public static final Map<String, BufferedImage> images = new ConcurrentHashMap<>();

	public static void capture(RenderTarget target, String stage) {
		int width = target.width;
		int height = target.height;
		GpuTexture texture = target.getColorTexture();
		int size = texture.getFormat().blockSize();
		String name = label + "-" + stage;
		GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Metadata test RGBA readback", 9, (long) width * height * size);
		RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, () -> {
			try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
				BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
				for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
					int offset = (x + y * width) * size;
					int red = view.data().get(offset) & 255;
					int green = view.data().get(offset + 1) & 255;
					int blue = size == 4 ? view.data().get(offset + 2) & 255 : 0;
					int alpha = size == 4 ? view.data().get(offset + 3) & 255 : 255;
					image.setRGB(x, height - y - 1, alpha << 24 | red << 16 | green << 8 | blue);
				}
				Path path = FabricLoader.getInstance().getGameDir().resolve("../../../build").normalize().resolve(name + ".png");
				ImageIO.write(image, "png", path.toFile());
				System.out.println("ColorProgress dim RGBA PNG " + path);
				images.put(stage, image);
			} catch (IOException e) {
				throw new AssertionError(e);
			} finally {
				buffer.close();
			}
		}, 0);
	}

	private GuiMetadataReadback() {}
}
