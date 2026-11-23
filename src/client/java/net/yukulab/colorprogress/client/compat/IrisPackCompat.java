package net.yukulab.colorprogress.client.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.yukulab.colorprogress.iris.IrisShaderPackConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Whether Iris is running the ColorProgress shader pack right now. The answer is never cached between calls (the
 * player can switch packs at any time); only the reflective handles are. Callers on a hot path ask once per
 * submit or build group and reuse the answer. A failure to read Iris stops this probe only: it reports
 * {@code false} from then on and has no say over the id handling of the callers.
 */
public final class IrisPackCompat {
	private static final Logger LOGGER = LoggerFactory.getLogger(IrisPackCompat.class);
	private static boolean unavailable = !FabricLoader.getInstance().isModLoaded("iris");
	private static Probe probe;

	private IrisPackCompat() { }

	/** The part of Iris this probe reads; replaced in tests, reflective otherwise. */
	public interface Probe {
		boolean isColorProgressPackActive() throws Throwable;
	}

	/** Replaces the probe (tests); {@code null} resolves Iris by reflection again. */
	public static synchronized void useProbe(Probe replacement) {
		probe = replacement;
		unavailable = replacement == null && !FabricLoader.getInstance().isModLoaded("iris");
	}

	public static boolean isColorProgressPackActive() {
		if (unavailable) {
			return false;
		}
		Probe current = probe;
		if (current == null) {
			try {
				current = new ReflectiveProbe();
			} catch (Throwable throwable) {
				stop("Iris shader pack state is unavailable", throwable);
				return false;
			}
			probe = current;
		}
		try {
			return current.isColorProgressPackActive();
		} catch (Throwable throwable) {
			stop("Unable to read the active Iris shader pack", throwable);
			return false;
		}
	}

	private static void stop(String message, Throwable throwable) {
		unavailable = true;
		LOGGER.warn("{}; the ColorProgress shader pack is treated as inactive for block ids", message, throwable);
	}

	private static final class ReflectiveProbe implements Probe {
		private final MethodHandle getCurrentPackName;
		private final MethodHandle isPackInUseQuick;

		private ReflectiveProbe() throws ReflectiveOperationException {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
			getCurrentPackName = lookup.findStatic(iris, "getCurrentPackName", MethodType.methodType(String.class));
			isPackInUseQuick = lookup.findStatic(iris, "isPackInUseQuick", MethodType.methodType(boolean.class));
		}

		@Override
		public boolean isColorProgressPackActive() throws Throwable {
			return (boolean) isPackInUseQuick.invokeExact()
				&& IrisShaderPackConfig.PACK_NAME.equals((String) getCurrentPackName.invokeExact());
		}
	}
}
