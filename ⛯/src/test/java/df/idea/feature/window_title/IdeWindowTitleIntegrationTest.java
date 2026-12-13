// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.SystemInfoRt;
import df.idea.support.Assertions;
import java.awt.Point;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
// 2026-12-13
// "Add interactive window title triggers and rename popup action":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/10
public final class IdeWindowTitleIntegrationTest {
	private static final Assertions A = new Assertions();
	/**
	 * - @used-by build.ps1
	 */
	public static void main(String[] args) throws Exception {
		verifyNoHardInternalOrJnaReferencesInProductionBytecode();
		verifyHeaderComponentNameMatchesPlatformClass();
		verifyRealWin32SystemMenuRoundTrip();
		System.out.println("IDE_WINDOW_TITLE_INTEGRATION_PASSED=" + A.passedCount() + " assertions");
	}
	/**
	 * - @used-by {@link IdeWindowTitleIntegrationTest#main(String[])}
	 */
	private static void verifyHeaderComponentNameMatchesPlatformClass() throws Exception {
		Class<?> platformClass = Class.forName(
			"com.intellij.openapi.wm.impl.customFrameDecorations.header.titleLabel.SimpleCustomDecorationPath$SimpleCustomDecorationPathComponent"
		);
		A.assertEquals(
			"target component simple name matches IntelliJ Platform class",
			WindowHeaderTitleMouseAdapter.TARGET_COMPONENT_SIMPLE_NAME,
			platformClass.getSimpleName()
		);
	}
	/**
	 * - @used-by {@link IdeWindowTitleIntegrationTest#main(String[])}
	 */
	private static void verifyNoHardInternalOrJnaReferencesInProductionBytecode() throws Exception {
		List<String> classResources = List.of(
			"df/idea/feature/window_title/CustomTitleProjectService.class",
			"df/idea/feature/window_title/CustomFrameTitleBuilder.class",
			"df/idea/feature/window_title/WindowTitleFrameController.class",
			"df/idea/feature/window_title/WindowHeaderTitleMouseAdapter.class",
			"df/idea/feature/window_title/Win32SystemMenuBridge.class",
			"df/idea/feature/window_title/SetWindowTitleAction.class",
			"df/idea/feature/window_title/WindowTitleStartupActivity.class"
		);
		ClassLoader loader = CustomTitleProjectService.class.getClassLoader();
		for (String resource : classResources) {
			try (InputStream in = loader.getResourceAsStream(resource)) {
				A.assertTrue("bytecode resource exists: " + resource, null != in);
				String latin1 = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
				A.assertTrue(
					"no ApiStatus$Internal reference in " + resource,
					!latin1.contains("ApiStatus$Internal")
				);
				A.assertTrue(
					"no hard compile-time com/sun/jna/ constant-pool descriptor in " + resource,
					!latin1.contains("Lcom/sun/jna/")
				);
			}
		}
	}
	/**
	 * - @used-by {@link IdeWindowTitleIntegrationTest#main(String[])}
	 */
	private static void verifyRealWin32SystemMenuRoundTrip() throws Exception {
		if (SystemInfoRt.isWindows) {
			Path ideaHome = Path.of("C:/Program Files/JetBrains/IntelliJ IDEA 2026.3");
			Path jnaJar = ideaHome.resolve("plugins/jna-plugin/lib/modules/intellij.libraries.jna.jar");
			Path jnaNativeDir = ideaHome.resolve("plugins/jna-plugin/lib/jna/amd64");
			if (Files.isRegularFile(jnaJar) && Files.isDirectory(jnaNativeDir)) {
				System.setProperty("jna.boot.library.path", jnaNativeDir.toString());
				try (URLClassLoader jnaLoader = new URLClassLoader(new URL[]{jnaJar.toUri().toURL()}, IdeWindowTitleIntegrationTest.class.getClassLoader())) {
					Win32SystemMenuBridge.NativeWin32MenuApi api = Win32SystemMenuBridge.ReflectiveJnaApi.bindJna(jnaLoader);
					A.assertTrue("ReflectiveJnaApi binds against real IDEA 2026.3 JNA jar", null != api);
					JFrame[] holder = new JFrame[1];
					SwingUtilities.invokeAndWait(() -> {
						JFrame frame = new JFrame("df.idea real Win32 test");
						frame.setSize(120, 80);
						frame.setUndecorated(false);
						frame.addNotify();
						holder[0] = frame;
					});
					JFrame frame = holder[0];
					Disposable root = Disposer.newDisposable("real-win32-test");
					CountDownLatch triggered = new CountDownLatch(1);
					CountDownLatch captionTriggered = new CountDownLatch(1);
					AtomicReference<Point> captionPoint = new AtomicReference<>();
					try {
						boolean attached = Win32SystemMenuBridge.attach(
							frame,
							api,
							triggered::countDown,
							pt -> {
								captionPoint.set(pt);
								captionTriggered.countDown();
							},
							SwingUtilities::invokeLater,
							root
						);
						A.assertTrue("Win32SystemMenuBridge attached to real Windows HWND", attached);
						long hwnd = api.getWindowHandle(frame);
						A.assertTrue("resolved non-zero real HWND", 0L != hwnd);
						A.assertTrue("real ChangeWindowMessageFilterEx succeeds on HWND", api.allowWindowMessage(hwnd, Win32SystemMenuBridge.WM_SYSCOMMAND));
						Class<?> nativeLibClass = Class.forName("com.sun.jna.NativeLibrary", true, jnaLoader);
						Class<?> pointerClass = Class.forName("com.sun.jna.Pointer", true, jnaLoader);
						Object user32 = nativeLibClass.getMethod("getInstance", String.class).invoke(null, "user32");
						Method getFn = nativeLibClass.getMethod("getFunction", String.class, int.class);
						Object sendMessageW = getFn.invoke(user32, "SendMessageW", 1);
						Method createConstant = pointerClass.getMethod("createConstant", long.class);
						Method invokePointer = sendMessageW.getClass().getMethod("invokePointer", Object[].class);
						invokePointer.invoke(
							sendMessageW,
							(Object) new Object[]{
								createConstant.invoke(null, hwnd),
								Win32SystemMenuBridge.WM_SYSCOMMAND,
								createConstant.invoke(null, (long) Win32SystemMenuBridge.MENU_ITEM_ID),
								createConstant.invoke(null, 0L)
							}
						);
						A.assertTrue(
							"real Win32 SendMessageW(WM_SYSCOMMAND, 0x7DF0) triggered rename callback",
							triggered.await(5, TimeUnit.SECONDS)
						);
						long captionLParam = (24L << 16) | 410L;
						invokePointer.invoke(
							sendMessageW,
							(Object) new Object[]{
								createConstant.invoke(null, hwnd),
								Win32SystemMenuBridge.WM_NCRBUTTONDOWN,
								createConstant.invoke(null, (long) Win32SystemMenuBridge.HTCAPTION),
								createConstant.invoke(null, captionLParam)
							}
						);
						invokePointer.invoke(
							sendMessageW,
							(Object) new Object[]{
								createConstant.invoke(null, hwnd),
								Win32SystemMenuBridge.WM_NCRBUTTONUP,
								createConstant.invoke(null, (long) Win32SystemMenuBridge.HTCAPTION),
								createConstant.invoke(null, captionLParam)
							}
						);
						A.assertTrue(
							"real Win32 SendMessageW(WM_NCRBUTTONUP, HTCAPTION) triggered caption callback",
							captionTriggered.await(5, TimeUnit.SECONDS)
						);
						A.assertEquals("real Win32 caption right-click delivered exact screen point", new Point(410, 24), captionPoint.get());
						Disposer.dispose(root);
					}
					finally {
						Disposer.dispose(root);
						SwingUtilities.invokeAndWait(frame::dispose);
					}
				}
			}
		}
	}
}
