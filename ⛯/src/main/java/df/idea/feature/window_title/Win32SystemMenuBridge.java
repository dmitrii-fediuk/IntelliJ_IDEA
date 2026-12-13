// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.ide.plugins.IdeaPluginDescriptor;
import com.intellij.ide.plugins.PluginManagerCore;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.extensions.PluginId;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.SystemInfoRt;
import java.awt.Point;
import java.awt.Window;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add interactive window title triggers and rename popup action":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/10
public final class Win32SystemMenuBridge {
	static final int GWL_WNDPROC = -4;
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	static final int HTCAPTION = 2;
	static final int MENU_ITEM_ID = 0x7DF0;
	static final String MENU_ITEM_LABEL = "Set Window Title...";
	static final int MENU_SEPARATOR_ID = 0x7DE0;
	static final int MF_BYCOMMAND = 0x0000;
	static final int MF_SEPARATOR = 0x0800;
	static final int MF_STRING = 0x0000;
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	static final int MSGFLT_ALLOW = 1;
	static final int SW_RESTORE = 9;
	static final int WM_NCDESTROY = 0x0082;
	static final int WM_NCRBUTTONDOWN = 0x00A4;
	static final int WM_NCRBUTTONUP = 0x00A5;
	static final int WM_SYSCOMMAND = 0x0112;
	private static final int ALT_CALLING_CONVENTION = 1;
	private static final String JNA_PLUGIN_ID = "com.intellij.modules.jna";
	private static final Logger LOG = Logger.getInstance(Win32SystemMenuBridge.class);
	private static final Set<Object> RETAINED_CALLBACKS = Collections.synchronizedSet(
		Collections.newSetFromMap(new IdentityHashMap<>())
	);
	private static final int SYSCOMMAND_MASK = 0xFFF0;
	/**
	 * - @used-by non-instantiable utility class
	 */
	private Win32SystemMenuBridge() {}
	/**
	 * - @used-by {@link WindowTitleUiTest#testWin32BridgeRacePreseededPrevProcAndFailedRestoreRetention()}
	 * - @used-by {@link WindowTitleUiTest#testWin32SystemMenuBridgeLifecycleAndCommandFiltering()}
	 */
	static boolean attach(
		@NotNull JFrame frame,
		@NotNull NativeWin32MenuApi api,
		@NotNull Runnable onRenameRequested,
		@NotNull Executor uiExecutor,
		@NotNull Disposable parentDisposable
	) {
		return attach(frame, api, onRenameRequested, null, uiExecutor, parentDisposable);
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link IdeWindowTitleIntegrationTest#verifyRealWin32SystemMenuRoundTrip()}
	 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Executor, Disposable)}
	 * - @used-by {@link Win32SystemMenuBridge#attachIfSupported(JFrame, Runnable, Consumer, Disposable)}
	 * - @used-by {@link WindowTitleUiTest#testWin32CaptionRightClickUipiAndForegroundActivation()}
	 */
	static boolean attach(
		@NotNull JFrame frame,
		@NotNull NativeWin32MenuApi api,
		@NotNull Runnable onRenameRequested,
		@Nullable Consumer<Point> onCaptionRightClick,
		@NotNull Executor uiExecutor,
		@NotNull Disposable parentDisposable
	) {
		boolean r = false;
		long hwnd = api.getWindowHandle(frame);
		if (0L != hwnd) {
			api.allowWindowMessage(hwnd, WM_SYSCOMMAND);
			long hmenu = api.getSystemMenu(hwnd);
			if (0L != hmenu) {
				boolean sepAdded = api.appendMenuSeparator(hmenu, MENU_SEPARATOR_ID);
				boolean itemAdded = api.appendMenuItem(hmenu, MENU_ITEM_ID, MENU_ITEM_LABEL);
				if (!itemAdded) {
					if (sepAdded) {
						api.deleteMenuItem(hmenu, MENU_SEPARATOR_ID);
					}
				}
				else {
					AtomicBoolean active = new AtomicBoolean(true);
					AtomicBoolean destroyed = new AtomicBoolean(false);
					AtomicLong previousProcRef = new AtomicLong(api.getCurrentWindowProc(hwnd));
					AtomicReference<Object> callbackRefHolder = new AtomicReference<>();
					WndProcMessageHandler handler = (windowHandle, msg, wParam, lParam) -> {
						long msgResult;
						if (active.get() && WM_SYSCOMMAND == msg && MENU_ITEM_ID == (int) (wParam & SYSCOMMAND_MASK)) {
							api.bringWindowToForeground(windowHandle);
							uiExecutor.execute(onRenameRequested);
							msgResult = 0L;
						}
						else if (active.get() && null != onCaptionRightClick && WM_NCRBUTTONDOWN == msg && HTCAPTION == (int) wParam) {
							msgResult = 0L;
						}
						else if (active.get() && null != onCaptionRightClick && WM_NCRBUTTONUP == msg && HTCAPTION == (int) wParam) {
							Point screenPoint = unpackScreenPoint(lParam);
							api.bringWindowToForeground(windowHandle);
							uiExecutor.execute(() -> onCaptionRightClick.accept(screenPoint));
							msgResult = 0L;
						}
						else {
							if (WM_NCDESTROY == msg) {
								active.set(false);
								destroyed.set(true);
								Object cb = callbackRefHolder.get();
								if (null != cb) {
									RETAINED_CALLBACKS.remove(cb);
								}
							}
							long prev = previousProcRef.get();
							msgResult = 0L != prev ? api.callWindowProc(prev, windowHandle, msg, wParam, lParam) : 0L;
						}
						return msgResult;
					};
					InstalledWndProc installed = api.installWindowProc(hwnd, handler);
					if (null == installed || 0L == installed.previousProc) {
						api.deleteMenuItem(hmenu, MENU_ITEM_ID);
						if (sepAdded) {
							api.deleteMenuItem(hmenu, MENU_SEPARATOR_ID);
						}
					}
					else {
						previousProcRef.set(installed.previousProc);
						callbackRefHolder.set(installed.callbackRef);
						if (destroyed.get()) {
							RETAINED_CALLBACKS.remove(installed.callbackRef);
						}
						else {
							RETAINED_CALLBACKS.add(installed.callbackRef);
							if (destroyed.get()) {
								RETAINED_CALLBACKS.remove(installed.callbackRef);
							}
						}
						Disposer.register(parentDisposable, () -> {
							if (active.compareAndSet(true, false)) {
								try {
									if (installed.installedProc == api.getCurrentWindowProc(hwnd)
										&& api.restoreWindowProc(hwnd, installed.previousProc)) {
										RETAINED_CALLBACKS.remove(installed.callbackRef);
									}
									api.deleteMenuItem(hmenu, MENU_ITEM_ID);
									if (sepAdded) {
										api.deleteMenuItem(hmenu, MENU_SEPARATOR_ID);
									}
								}
								catch (LinkageError | RuntimeException e) {
									LOG.debug("Failed to detach Win32 system menu bridge cleanly", e);
								}
							}
						});
						r = true;
					}
				}
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link WindowTitleStartupActivity#ensureAttached(Project, JFrame)}
	 */
	public static boolean attachIfSupported(
		@NotNull JFrame frame,
		@NotNull Runnable onRenameRequested,
		@Nullable Consumer<Point> onCaptionRightClick,
		@NotNull Disposable parentDisposable
	) {
		boolean r = false;
		if (SystemInfoRt.isWindows) {
			try {
				ClassLoader jnaLoader = resolveJnaClassLoader();
				if (null != jnaLoader) {
					NativeWin32MenuApi api = ReflectiveJnaApi.bindJna(jnaLoader);
					if (null != api) {
						r = attach(frame, api, onRenameRequested, onCaptionRightClick, SwingUtilities::invokeLater, parentDisposable);
					}
				}
			}
			catch (LinkageError | RuntimeException e) {
				LOG.warn("Skipped Win32 system menu bridge due to unavailable JNA runtime", e);
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link Win32SystemMenuBridge#resolveJnaClassLoader()}
	 */
	private static boolean canLoadJna(@Nullable ClassLoader loader) {
		boolean r = false;
		if (null != loader) {
			try {
				Class.forName("com.sun.jna.Native", false, loader);
				r = true;
			}
			catch (ClassNotFoundException | LinkageError ignored) {
				r = false;
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#testWin32BridgeRacePreseededPrevProcAndFailedRestoreRetention()}
	 */
	static boolean isCallbackRetained(@Nullable Object callbackRef) {
		return null != callbackRef && RETAINED_CALLBACKS.contains(callbackRef);
	}
	/**
	 * - @used-by {@link Win32SystemMenuBridge#attachIfSupported(JFrame, Runnable, Consumer, Disposable)}
	 * - @uses com.intellij.ide.plugins.PluginManagerCore
	 */
	private static @Nullable ClassLoader resolveJnaClassLoader() {
		ClassLoader r = null;
		ClassLoader ownLoader = Win32SystemMenuBridge.class.getClassLoader();
		if (canLoadJna(ownLoader)) {
			r = ownLoader;
		}
		else {
			try {
				IdeaPluginDescriptor jnaPlugin = PluginManagerCore.getPlugin(PluginId.getId(JNA_PLUGIN_ID));
				if (null != jnaPlugin) {
					ClassLoader pluginLoader = jnaPlugin.getPluginClassLoader();
					if (canLoadJna(pluginLoader)) {
						r = pluginLoader;
					}
					else {
						Method getContentModules = jnaPlugin.getClass().getMethod("getContentModules");
						Object modulesObj = getContentModules.invoke(jnaPlugin);
						if (modulesObj instanceof List<?> modules) {
							for (Object mod : modules) {
								if (mod instanceof IdeaPluginDescriptor desc && canLoadJna(desc.getPluginClassLoader())) {
									r = desc.getPluginClassLoader();
									break;
								}
							}
						}
					}
				}
			}
			catch (LinkageError | ReflectiveOperationException | RuntimeException e) {
				LOG.debug("Unable to locate JNA plugin classloader", e);
			}
		}
		return r;
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
	 * - @used-by {@link WindowTitleUiTest#testResolveScreenAnchorClampingAndScaling()}
	 */
	static @NotNull Point unpackScreenPoint(long lParam) {
		int x = (short) (lParam & 0xFFFFL);
		int y = (short) ((lParam >>> 16) & 0xFFFFL);
		return new Point(x, y);
	}
	static final class InstalledWndProc {
		final Object callbackRef;
		final long installedProc;
		final long previousProc;
		/**
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#installWindowProc(long, WndProcMessageHandler)}
		 */
		InstalledWndProc(long previousProc, long installedProc, @NotNull Object callbackRef) {
			this.previousProc = previousProc;
			this.installedProc = installedProc;
			this.callbackRef = callbackRef;
		}
	}
	interface NativeWin32MenuApi {
		// 2026-12-14
		// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
		// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
		/**
		 * - @used-by {@link IdeWindowTitleIntegrationTest#verifyRealWin32SystemMenuRoundTrip()}
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#allowWindowMessage(long, int)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#allowWindowMessage(long, int)}
		 */
		default boolean allowWindowMessage(long windowHandle, int msg) {
			return false;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#appendMenuItem(long, int, String)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#appendMenuItem(long, int, String)}
		 */
		boolean appendMenuItem(long menuHandle, int commandId, @NotNull String label);
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#appendMenuSeparator(long, int)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#appendMenuSeparator(long, int)}
		 */
		boolean appendMenuSeparator(long menuHandle, int commandId);
		// 2026-12-14
		// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
		// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#bringWindowToForeground(long)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#bringWindowToForeground(long)}
		 */
		default void bringWindowToForeground(long windowHandle) {}
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#callWindowProc(long, long, int, long, long)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#callWindowProc(long, long, int, long, long)}
		 */
		long callWindowProc(long prevProc, long windowHandle, int msg, long wParam, long lParam);
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#deleteMenuItem(long, int)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#deleteMenuItem(long, int)}
		 */
		void deleteMenuItem(long menuHandle, int commandId);
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getCurrentWindowProc(long)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#getCurrentWindowProc(long)}
		 */
		long getCurrentWindowProc(long windowHandle);
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getSystemMenu(long)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#getSystemMenu(long)}
		 */
		long getSystemMenu(long windowHandle);
		/**
		 * - @used-by {@link IdeWindowTitleIntegrationTest#verifyRealWin32SystemMenuRoundTrip()}
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getWindowHandle(JFrame)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#getWindowHandle(JFrame)}
		 */
		long getWindowHandle(@NotNull JFrame frame);
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#installWindowProc(long, WndProcMessageHandler)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#installWindowProc(long, WndProcMessageHandler)}
		 */
		@Nullable InstalledWndProc installWindowProc(long windowHandle, @NotNull WndProcMessageHandler handler);
		/**
		 * - @used-by {@link Win32SystemMenuBridge#attach(JFrame, NativeWin32MenuApi, Runnable, Consumer, Executor, Disposable)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#restoreWindowProc(long, long)}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#restoreWindowProc(long, long)}
		 */
		boolean restoreWindowProc(long windowHandle, long previousProc);
	}
	static final class ReflectiveJnaApi implements NativeWin32MenuApi {
		private final Object appendMenuW;
		private final Class<?> callbackProxyClass;
		private final Object callWindowProcW;
		// 2026-12-14
		// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
		// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
		private final @Nullable Object changeWindowMessageFilterEx;
		private final Method createConstant;
		private final Object deleteMenu;
		private final Method getFunctionPointer;
		private final Object getSystemMenu;
		private final Object getWindowLongPtrW;
		private final Method getWindowPointer;
		private final Method invokeInt;
		private final Method invokePointer;
		private final @Nullable Object isIconic;
		private final ClassLoader jnaLoader;
		private final Method nativeValue;
		private final Class<?> pointerClass;
		private final @Nullable Object setForegroundWindow;
		private final Object setWindowLongPtrW;
		private final @Nullable Object showWindow;
		private final Class<?> stdCallClass;
		private final Class<?> wStringClass;
		/**
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#bindJna(ClassLoader)}
		 */
		private ReflectiveJnaApi(
			@NotNull ClassLoader jnaLoader,
			@NotNull Class<?> pointerClass,
			@NotNull Class<?> wStringClass,
			@NotNull Class<?> callbackProxyClass,
			@NotNull Class<?> stdCallClass,
			@NotNull Method getWindowPointer,
			@NotNull Method createConstant,
			@NotNull Method nativeValue,
			@NotNull Method getFunctionPointer,
			@NotNull Method invokeInt,
			@NotNull Method invokePointer,
			@NotNull Object getSystemMenu,
			@NotNull Object appendMenuW,
			@NotNull Object deleteMenu,
			@NotNull Object getWindowLongPtrW,
			@NotNull Object setWindowLongPtrW,
			@NotNull Object callWindowProcW,
			@Nullable Object changeWindowMessageFilterEx,
			@Nullable Object isIconic,
			@Nullable Object showWindow,
			@Nullable Object setForegroundWindow
		) {
			this.jnaLoader = jnaLoader;
			this.pointerClass = pointerClass;
			this.wStringClass = wStringClass;
			this.callbackProxyClass = callbackProxyClass;
			this.stdCallClass = stdCallClass;
			this.getWindowPointer = getWindowPointer;
			this.createConstant = createConstant;
			this.nativeValue = nativeValue;
			this.getFunctionPointer = getFunctionPointer;
			this.invokeInt = invokeInt;
			this.invokePointer = invokePointer;
			this.getSystemMenu = getSystemMenu;
			this.appendMenuW = appendMenuW;
			this.deleteMenu = deleteMenu;
			this.getWindowLongPtrW = getWindowLongPtrW;
			this.setWindowLongPtrW = setWindowLongPtrW;
			this.callWindowProcW = callWindowProcW;
			this.changeWindowMessageFilterEx = changeWindowMessageFilterEx;
			this.isIconic = isIconic;
			this.showWindow = showWindow;
			this.setForegroundWindow = setForegroundWindow;
		}
		/**
		 * - @used-by {@link IdeWindowTitleIntegrationTest#verifyRealWin32SystemMenuRoundTrip()}
		 * - @used-by {@link Win32SystemMenuBridge#attachIfSupported(JFrame, Runnable, Consumer, Disposable)}
		 * - @uses com.intellij.jna.JnaLoader
		 * - @uses com.sun.jna.Native
		 */
		static @Nullable NativeWin32MenuApi bindJna(@NotNull ClassLoader jnaLoader) {
			NativeWin32MenuApi r = null;
			try {
				tryLoadIdeaJna(jnaLoader);
				Class<?> nativeClass = Class.forName("com.sun.jna.Native", true, jnaLoader);
				Class<?> nativeLibClass = Class.forName("com.sun.jna.NativeLibrary", true, jnaLoader);
				Class<?> functionClass = Class.forName("com.sun.jna.Function", true, jnaLoader);
				Class<?> pointerClass = Class.forName("com.sun.jna.Pointer", true, jnaLoader);
				Class<?> wStringClass = Class.forName("com.sun.jna.WString", true, jnaLoader);
				Class<?> callbackClass = Class.forName("com.sun.jna.Callback", true, jnaLoader);
				Class<?> callbackProxyClass = Class.forName("com.sun.jna.CallbackProxy", true, jnaLoader);
				Class<?> callbackRefClass = Class.forName("com.sun.jna.CallbackReference", true, jnaLoader);
				Class<?> stdCallClass = Class.forName("com.sun.jna.win32.StdCall", true, jnaLoader);
				Object user32 = nativeLibClass.getMethod("getInstance", String.class).invoke(null, "user32");
				Method getFn = nativeLibClass.getMethod("getFunction", String.class, int.class);
				int ptrSize = nativeClass.getField("POINTER_SIZE").getInt(null);
				String getLongName = 8 == ptrSize ? "GetWindowLongPtrW" : "GetWindowLongW";
				String setLongName = 8 == ptrSize ? "SetWindowLongPtrW" : "SetWindowLongW";
				r = new ReflectiveJnaApi(
					jnaLoader,
					pointerClass,
					wStringClass,
					callbackProxyClass,
					stdCallClass,
					nativeClass.getMethod("getWindowPointer", Window.class),
					pointerClass.getMethod("createConstant", long.class),
					pointerClass.getMethod("nativeValue", pointerClass),
					callbackRefClass.getMethod("getFunctionPointer", callbackClass),
					functionClass.getMethod("invokeInt", Object[].class),
					functionClass.getMethod("invokePointer", Object[].class),
					getFn.invoke(user32, "GetSystemMenu", ALT_CALLING_CONVENTION),
					getFn.invoke(user32, "AppendMenuW", ALT_CALLING_CONVENTION),
					getFn.invoke(user32, "DeleteMenu", ALT_CALLING_CONVENTION),
					getFn.invoke(user32, getLongName, ALT_CALLING_CONVENTION),
					getFn.invoke(user32, setLongName, ALT_CALLING_CONVENTION),
					getFn.invoke(user32, "CallWindowProcW", ALT_CALLING_CONVENTION),
					tryLookupFunction(getFn, user32, "ChangeWindowMessageFilterEx"),
					tryLookupFunction(getFn, user32, "IsIconic"),
					tryLookupFunction(getFn, user32, "ShowWindow"),
					tryLookupFunction(getFn, user32, "SetForegroundWindow")
				);
			}
			catch (LinkageError | ReflectiveOperationException | RuntimeException e) {
				LOG.debug("Failed to bind reflective JNA Win32 menu API", e);
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#bindJna(ClassLoader)}
		 * - @uses com.intellij.jna.JnaLoader
		 */
		private static void tryLoadIdeaJna(@NotNull ClassLoader jnaLoader) {
			try {
				Class<?> loaderClass = Class.forName("com.intellij.jna.JnaLoader", true, jnaLoader);
				loaderClass.getMethod("load").invoke(null);
			}
			catch (LinkageError | ReflectiveOperationException ignored) {
				LOG.debug("JnaLoader helper unavailable; falling back to direct JNA load");
			}
		}
		// 2026-12-14
		// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
		// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
		/**
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#bindJna(ClassLoader)}
		 */
		private static @Nullable Object tryLookupFunction(
			@NotNull Method getFn,
			@NotNull Object user32,
			@NotNull String name
		) {
			Object r = null;
			try {
				r = getFn.invoke(user32, name, ALT_CALLING_CONVENTION);
			}
			catch (ReflectiveOperationException | RuntimeException ignored) {
				LOG.debug("Optional user32 function unavailable: " + name);
			}
			return r;
		}
		// 2026-12-14
		// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
		// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#allowWindowMessage(long, int)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#allowWindowMessage(long, int)
		 */
		@Override
		public boolean allowWindowMessage(long windowHandle, int msg) {
			boolean r = false;
			if (null != changeWindowMessageFilterEx) {
				try {
					int res = (Integer) invokeInt.invoke(
						changeWindowMessageFilterEx,
						(Object) new Object[]{toPointer(windowHandle), msg, MSGFLT_ALLOW, null}
					);
					r = 0 != res;
				}
				catch (ReflectiveOperationException e) {
					LOG.debug("ChangeWindowMessageFilterEx failed", e);
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuItem(long, int, String)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuItem(long, int, String)
		 */
		@Override
		public boolean appendMenuItem(long menuHandle, int commandId, @NotNull String label) {
			boolean r = false;
			try {
				Object wLabel = wStringClass.getConstructor(String.class).newInstance(label);
				int res = (Integer) invokeInt.invoke(
					appendMenuW,
					(Object) new Object[]{toPointer(menuHandle), MF_STRING, toPointer(commandId), wLabel}
				);
				r = 0 != res;
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("AppendMenuW item failed", e);
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuSeparator(long, int)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuSeparator(long, int)
		 */
		@Override
		public boolean appendMenuSeparator(long menuHandle, int commandId) {
			boolean r = false;
			try {
				int res = (Integer) invokeInt.invoke(
					appendMenuW,
					(Object) new Object[]{toPointer(menuHandle), MF_SEPARATOR, toPointer(commandId), null}
				);
				r = 0 != res;
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("AppendMenuW separator failed", e);
			}
			return r;
		}
		// 2026-12-14
		// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
		// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#bringWindowToForeground(long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#bringWindowToForeground(long)
		 */
		@Override
		public void bringWindowToForeground(long windowHandle) {
			try {
				Object hwndPtr = toPointer(windowHandle);
				if (null != isIconic && null != showWindow) {
					int iconic = (Integer) invokeInt.invoke(isIconic, (Object) new Object[]{hwndPtr});
					if (0 != iconic) {
						invokeInt.invoke(showWindow, (Object) new Object[]{hwndPtr, SW_RESTORE});
					}
				}
				if (null != setForegroundWindow) {
					invokeInt.invoke(setForegroundWindow, (Object) new Object[]{hwndPtr});
				}
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("Win32 foreground activation failed", e);
			}
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#callWindowProc(long, long, int, long, long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#callWindowProc(long, long, int, long, long)
		 */
		@Override
		public long callWindowProc(long prevProc, long windowHandle, int msg, long wParam, long lParam) {
			long r = 0L;
			try {
				Object ptr = invokePointer.invoke(
					callWindowProcW,
					(Object) new Object[]{
						toPointer(prevProc),
						toPointer(windowHandle),
						msg,
						toPointer(wParam),
						toPointer(lParam)
					}
				);
				r = fromPointer(ptr);
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("CallWindowProcW failed", e);
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#deleteMenuItem(long, int)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#deleteMenuItem(long, int)
		 */
		@Override
		public void deleteMenuItem(long menuHandle, int commandId) {
			try {
				invokeInt.invoke(
					deleteMenu,
					(Object) new Object[]{toPointer(menuHandle), commandId, MF_BYCOMMAND}
				);
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("DeleteMenu failed", e);
			}
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#callWindowProc(long, long, int, long, long)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getCurrentWindowProc(long)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getSystemMenu(long)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getWindowHandle(JFrame)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#installWindowProc(long, WndProcMessageHandler)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#restoreWindowProc(long, long)}
		 */
		private long fromPointer(@Nullable Object ptr) throws ReflectiveOperationException {
			return null != ptr ? (Long) nativeValue.invoke(null, ptr) : 0L;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#getCurrentWindowProc(long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#getCurrentWindowProc(long)
		 */
		@Override
		public long getCurrentWindowProc(long windowHandle) {
			long r = 0L;
			try {
				Object ptr = invokePointer.invoke(
					getWindowLongPtrW,
					(Object) new Object[]{toPointer(windowHandle), GWL_WNDPROC}
				);
				r = fromPointer(ptr);
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("GetWindowLongPtrW failed", e);
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#getSystemMenu(long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#getSystemMenu(long)
		 */
		@Override
		public long getSystemMenu(long windowHandle) {
			long r = 0L;
			try {
				Object ptr = invokePointer.invoke(
					getSystemMenu,
					(Object) new Object[]{toPointer(windowHandle), Boolean.FALSE}
				);
				r = fromPointer(ptr);
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("GetSystemMenu failed", e);
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#getWindowHandle(JFrame)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#getWindowHandle(JFrame)
		 */
		@Override
		public long getWindowHandle(@NotNull JFrame frame) {
			long r = 0L;
			try {
				Object ptr = getWindowPointer.invoke(null, frame);
				r = fromPointer(ptr);
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("Native.getWindowPointer failed", e);
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#installWindowProc(long, WndProcMessageHandler)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#installWindowProc(long, WndProcMessageHandler)
		 */
		@Override
		public @Nullable InstalledWndProc installWindowProc(long windowHandle, @NotNull WndProcMessageHandler handler) {
			InstalledWndProc r = null;
			Object callbackProxy = null;
			try {
				Class<?>[] paramTypes = new Class<?>[]{pointerClass, int.class, pointerClass, pointerClass};
				callbackProxy = Proxy.newProxyInstance(
					jnaLoader,
					new Class<?>[]{callbackProxyClass, stdCallClass},
					(proxy, method, args) -> {
						Object res = null;
						String name = method.getName();
						if ("getParameterTypes".equals(name)) {
							res = paramTypes;
						}
						else if ("getReturnType".equals(name)) {
							res = pointerClass;
						}
						else if ("callback".equals(name) && null != args && 1 == args.length && args[0] instanceof Object[] cbArgs && 4 == cbArgs.length) {
							long h = fromPointer(cbArgs[0]);
							int m = (Integer) cbArgs[1];
							long w = fromPointer(cbArgs[2]);
							long l = fromPointer(cbArgs[3]);
							res = toPointer(handler.onMessage(h, m, w, l));
						}
						else if ("equals".equals(name)) {
							res = null != args && 1 == args.length && proxy == args[0];
						}
						else if ("hashCode".equals(name)) {
							res = System.identityHashCode(proxy);
						}
						else if ("toString".equals(name)) {
							res = "DfWin32SystemMenuWndProc";
						}
						return res;
					}
				);
				RETAINED_CALLBACKS.add(callbackProxy);
				Object callbackPtr = getFunctionPointer.invoke(null, callbackProxy);
				long installedAddress = fromPointer(callbackPtr);
				if (0L != installedAddress) {
					Object prevPtr = invokePointer.invoke(
						setWindowLongPtrW,
						(Object) new Object[]{toPointer(windowHandle), GWL_WNDPROC, callbackPtr}
					);
					long prevAddress = fromPointer(prevPtr);
					if (0L != prevAddress) {
						r = new InstalledWndProc(prevAddress, installedAddress, callbackProxy);
					}
				}
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("SetWindowLongPtrW install failed", e);
			}
			finally {
				if (null == r && null != callbackProxy) {
					RETAINED_CALLBACKS.remove(callbackProxy);
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#restoreWindowProc(long, long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#restoreWindowProc(long, long)
		 */
		@Override
		public boolean restoreWindowProc(long windowHandle, long previousProc) {
			boolean r = false;
			try {
				Object prevPtr = invokePointer.invoke(
					setWindowLongPtrW,
					(Object) new Object[]{toPointer(windowHandle), GWL_WNDPROC, toPointer(previousProc)}
				);
				r = 0L != fromPointer(prevPtr);
			}
			catch (ReflectiveOperationException e) {
				LOG.debug("SetWindowLongPtrW restore failed", e);
			}
			return r;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#allowWindowMessage(long, int)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#appendMenuItem(long, int, String)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#appendMenuSeparator(long, int)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#bringWindowToForeground(long)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#callWindowProc(long, long, int, long, long)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#deleteMenuItem(long, int)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getCurrentWindowProc(long)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#getSystemMenu(long)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#installWindowProc(long, WndProcMessageHandler)}
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#restoreWindowProc(long, long)}
		 */
		private @NotNull Object toPointer(long value) throws ReflectiveOperationException {
			return createConstant.invoke(null, value);
		}
	}
	interface WndProcMessageHandler {
		/**
		 * - @used-by {@link Win32SystemMenuBridge.ReflectiveJnaApi#installWindowProc(long, WndProcMessageHandler)}
		 * - @used-by {@link WindowTitleUiTest#testWin32BridgeRacePreseededPrevProcAndFailedRestoreRetention()}
		 * - @used-by {@link WindowTitleUiTest#testWin32CaptionRightClickUipiAndForegroundActivation()}
		 * - @used-by {@link WindowTitleUiTest#testWin32SystemMenuBridgeLifecycleAndCommandFiltering()}
		 * - @used-by {@link WindowTitleUiTest.FakeWin32MenuApi#installWindowProc(long, WndProcMessageHandler)}
		 */
		long onMessage(long windowHandle, int msg, long wParam, long lParam);
	}
}
