// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.Disposer;
import df.idea.support.Assertions;
import java.awt.Component;
import java.awt.Point;
import java.awt.event.ActionEvent;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add interactive window title triggers and rename popup action":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/10
public final class WindowTitleUiTest {
	private static final Assertions A = new Assertions();
	/**
	 * - @used-by build.ps1
	 */
	public static void main(String[] args) throws Exception {
		SwingUtilities.invokeAndWait(() -> {
			testHeaderMouseAdapterTriggersAndTracksDynamicComponents();
			testAwtFrameAdapterMatchesHeaderTitleWithoutContainerListeners();
			testWin32SystemMenuBridgeLifecycleAndCommandFiltering();
			testWin32BridgeRacePreseededPrevProcAndFailedRestoreRetention();
			testWin32CaptionRightClickUipiAndForegroundActivation();
			testSetWindowTitleInputFieldCommitAndReset();
			testResolveScreenAnchorClampingAndScaling();
			testActivePopupReplacementAndCleanup();
			testPostFocusDeactivationGuardCancelsHeavyweightPopupOnExternalFocusLoss();
		});
		System.out.println("WINDOW_TITLE_UI_TESTS_PASSED=" + A.passedCount() + " assertions");
		System.exit(0);
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#testAwtFrameAdapterMatchesHeaderTitleWithoutContainerListeners()}
	 * - @used-by {@link WindowTitleUiTest#testHeaderMouseAdapterTriggersAndTracksDynamicComponents()}
	 */
	private static @NotNull MouseEvent mouseRelease(@NotNull Component source, int x, int y, boolean popupTrigger) {
		return new MouseEvent(
			source,
			MouseEvent.MOUSE_RELEASED,
			System.currentTimeMillis(),
			0,
			x,
			y,
			1,
			popupTrigger,
			popupTrigger ? MouseEvent.BUTTON3 : MouseEvent.BUTTON1
		);
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testActivePopupReplacementAndCleanup() {
		JFrame frame = new JFrame("popup-lifecycle-test");
		AtomicInteger firstCancelled = new AtomicInteger();
		AtomicInteger secondCancelled = new AtomicInteger();
		try {
			Runnable first = firstCancelled::incrementAndGet;
			Runnable second = secondCancelled::incrementAndGet;
			SetWindowTitleAction.registerActivePopup(frame, first);
			A.assertEquals("initial registration does not cancel itself", 0, firstCancelled.get());
			SetWindowTitleAction.registerActivePopup(frame, second);
			A.assertEquals("re-trigger cancels prior active popup", 1, firstCancelled.get());
			A.assertEquals("new popup remains active", 0, secondCancelled.get());
			SetWindowTitleAction.clearActivePopup(frame, first);
			Runnable third = () -> {};
			SetWindowTitleAction.registerActivePopup(frame, third);
			A.assertEquals("stale clear did not drop second popup before third replacement", 1, secondCancelled.get());
			SetWindowTitleAction.clearActivePopup(frame, third);
		}
		finally {
			frame.dispose();
		}
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testAwtFrameAdapterMatchesHeaderTitleWithoutContainerListeners() {
		JFrame frame = new JFrame("awt-adapter-test");
		SimpleCustomDecorationPathComponent titleBar = new SimpleCustomDecorationPathComponent();
		JLabel titleLabel = new JLabel("title");
		titleBar.add(titleLabel);
		JPanel content = new JPanel();
		JLabel editorLabel = new JLabel("editor");
		content.add(editorLabel);
		JPanel container = new JPanel();
		container.add(titleBar);
		container.add(content);
		frame.setContentPane(container);
		AtomicInteger calls = new AtomicInteger();
		AtomicReference<Component> hitSource = new AtomicReference<>();
		Disposable root = Disposer.newDisposable("awt-frame-adapter");
		try {
			WindowHeaderTitleMouseAdapter adapter = WindowHeaderTitleMouseAdapter.attachToFrame(frame, (comp, pt) -> {
				calls.incrementAndGet();
				hitSource.set(comp);
			}, root);
			A.assertEquals("zero ContainerListeners attached to JRootPane", 0, frame.getRootPane().getContainerListeners().length);
			A.assertEquals("zero ContainerListeners attached to content panel", 0, content.getContainerListeners().length);
			MouseEvent editorRightClick = mouseRelease(editorLabel, 4, 4, true);
			adapter.onAwtMouseEvent(editorRightClick);
			A.assertEquals("right click on editor content ignored", 0, calls.get());
			A.assertTrue("editor right click not consumed", !editorRightClick.isConsumed());
			MouseEvent headerRightClick = mouseRelease(titleLabel, 8, 6, true);
			adapter.onAwtMouseEvent(headerRightClick);
			A.assertEquals("right click on header title label triggers rename", 1, calls.get());
			A.assertEquals("hit source is header label", titleLabel, hitSource.get());
			A.assertTrue("header right click consumed", headerRightClick.isConsumed());
		}
		finally {
			Disposer.dispose(root);
			frame.dispose();
		}
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testWin32BridgeRacePreseededPrevProcAndFailedRestoreRetention() {
		FakeWin32MenuApi raceApi = new FakeWin32MenuApi();
		raceApi.dispatchDuringInstall = true;
		raceApi.restoreSucceeds = false;
		JFrame frame = new JFrame("race-test");
		Disposable root = Disposer.newDisposable("win32-race-test");
		try {
			A.assertTrue("race bridge attaches", Win32SystemMenuBridge.attach(frame, raceApi, () -> {}, Runnable::run, root));
			A.assertEquals("message during installWindowProc forwarded to pre-seeded prevProc", 77L, raceApi.duringInstallResult);
			A.assertEquals("message during installWindowProc recorded forward", 1, raceApi.forwardedMessages.size());
			A.assertTrue("callback retained before dispose", Win32SystemMenuBridge.isCallbackRetained(raceApi.installedCallbackRef));
			Disposer.dispose(root);
			A.assertTrue("failed restoreWindowProc keeps callback retained until WM_NCDESTROY", Win32SystemMenuBridge.isCallbackRetained(raceApi.installedCallbackRef));
			raceApi.installedHandler.onMessage(raceApi.hwnd, Win32SystemMenuBridge.WM_NCDESTROY, 0L, 0L);
			A.assertTrue("WM_NCDESTROY releases retained callback", !Win32SystemMenuBridge.isCallbackRetained(raceApi.installedCallbackRef));
		}
		finally {
			Disposer.dispose(root);
			frame.dispose();
		}
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testHeaderMouseAdapterTriggersAndTracksDynamicComponents() {
		JPanel rootHeader = new JPanel();
		SimpleCustomDecorationPathComponent titleBar = new SimpleCustomDecorationPathComponent();
		JLabel label = new JLabel("proj - File.java - Administrator");
		titleBar.add(label);
		rootHeader.add(titleBar);
		AtomicInteger triggerCount = new AtomicInteger();
		AtomicReference<Component> lastSource = new AtomicReference<>();
		AtomicReference<Point> lastPoint = new AtomicReference<>();
		Disposable root = Disposer.newDisposable("header-mouse-test");
		try {
			WindowHeaderTitleMouseAdapter.attach(rootHeader, (component, point) -> {
				triggerCount.incrementAndGet();
				lastSource.set(component);
				lastPoint.set(point);
			}, root);
			MouseEvent leftClick = mouseRelease(label, 10, 5, false);
			label.dispatchEvent(leftClick);
			A.assertEquals("left click on label does not trigger rename", 0, triggerCount.get());
			A.assertTrue("left click is not consumed", !leftClick.isConsumed());
			MouseEvent rightClickLabel = mouseRelease(label, 12, 6, true);
			label.dispatchEvent(rightClickLabel);
			A.assertEquals("right click on child JBLabel triggers rename", 1, triggerCount.get());
			A.assertEquals("right click reports child label source", label, lastSource.get());
			A.assertEquals("right click reports exact point", new Point(12, 6), lastPoint.get());
			A.assertTrue("right click on label is consumed", rightClickLabel.isConsumed());
			MouseEvent rightClickPanel = mouseRelease(titleBar, 40, 8, true);
			titleBar.dispatchEvent(rightClickPanel);
			A.assertEquals("right click on SimpleCustomDecorationPathComponent triggers rename", 2, triggerCount.get());
			A.assertEquals("right click reports panel source", titleBar, lastSource.get());
			SimpleCustomDecorationPathComponent dynamicBar = new SimpleCustomDecorationPathComponent();
			JLabel dynamicLabel = new JLabel("rebuilt");
			dynamicBar.add(dynamicLabel);
			rootHeader.add(dynamicBar);
			MouseEvent dynamicRightClick = mouseRelease(dynamicLabel, 7, 3, true);
			dynamicLabel.dispatchEvent(dynamicRightClick);
			A.assertEquals("dynamically mounted title bar child triggers rename", 3, triggerCount.get());
			A.assertEquals("dynamic right click reports dynamic label", dynamicLabel, lastSource.get());
			Disposer.dispose(root);
			MouseEvent afterDispose = mouseRelease(label, 15, 5, true);
			label.dispatchEvent(afterDispose);
			A.assertEquals("disposed adapter no longer triggers rename", 3, triggerCount.get());
			A.assertTrue("after dispose event is not consumed", !afterDispose.isConsumed());
		}
		finally {
			Disposer.dispose(root);
		}
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testSetWindowTitleInputFieldCommitAndReset() {
		CustomTitleProjectService service = new CustomTitleProjectService();
		AtomicInteger closed = new AtomicInteger();
		try {
			JTextField field = SetWindowTitleAction.createInputField(
				service.getCustomTitle(),
				value -> {
					service.setCustomTitle(value);
					closed.incrementAndGet();
				}
			);
			A.assertEquals("empty initial field when custom title unset", "", field.getText());
			field.setText("  Work Session  ");
			field.postActionEvent();
			A.assertEquals("Enter commits trimmed custom title", "Work Session", service.getCustomTitle());
			A.assertEquals("Enter invokes close callback once", 1, closed.get());
			JTextField secondField = SetWindowTitleAction.createInputField(
				service.getCustomTitle(),
				value -> {
					service.setCustomTitle(value);
					closed.incrementAndGet();
				}
			);
			A.assertEquals("pre-fills existing custom title", "Work Session", secondField.getText());
			secondField.setText("   ");
			secondField.postActionEvent();
			A.assertEquals("blank Enter resets custom title to null", null, service.getCustomTitle());
			A.assertEquals("blank Enter invokes close callback", 2, closed.get());
		}
		finally {
			Disposer.dispose(service);
		}
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testPostFocusDeactivationGuardCancelsHeavyweightPopupOnExternalFocusLoss() {
		JFrame owner = new JFrame("popup-owner");
		JWindow popupWindow = new JWindow(owner);
		JTextField field = new JTextField(16);
		popupWindow.getContentPane().add(field);
		owner.addNotify();
		popupWindow.addNotify();
		AtomicInteger cancelled = new AtomicInteger();
		try {
			Runnable cleanup = SetWindowTitleAction.attachPostFocusDeactivationGuard(field, owner, cancelled::incrementAndGet);
			A.assertEquals("listener attached to heavyweight popup window", 1, popupWindow.getWindowFocusListeners().length);
			A.assertEquals("owner frame does not hold deactivation listener when heavyweight ancestor exists", 0, owner.getWindowFocusListeners().length);
			WindowFocusListener wfl = popupWindow.getWindowFocusListeners()[0];
			wfl.windowLostFocus(new WindowEvent(popupWindow, WindowEvent.WINDOW_LOST_FOCUS, null));
			A.assertEquals("pre-focus deactivation during taskbar handoff does not cancel popup", 0, cancelled.get());
			for (FocusListener fl : field.getFocusListeners()) {
				fl.focusGained(new FocusEvent(field, FocusEvent.FOCUS_GAINED));
			}
			wfl.windowLostFocus(new WindowEvent(popupWindow, WindowEvent.WINDOW_LOST_FOCUS, owner));
			A.assertEquals("focus transfer back to owner window does not cancel via external guard", 0, cancelled.get());
			wfl.windowLostFocus(new WindowEvent(popupWindow, WindowEvent.WINDOW_LOST_FOCUS, null));
			A.assertEquals("post-focus external OS deactivation cancels heavyweight popup", 1, cancelled.get());
			cleanup.run();
			A.assertEquals("cleanup unregisters listener from heavyweight popup window", 0, popupWindow.getWindowFocusListeners().length);
			for (WindowFocusListener remaining : popupWindow.getWindowFocusListeners()) {
				remaining.windowLostFocus(new WindowEvent(popupWindow, WindowEvent.WINDOW_LOST_FOCUS, null));
			}
			A.assertEquals("after cleanup deactivation does not re-trigger cancel", 1, cancelled.get());
		}
		finally {
			popupWindow.dispose();
			owner.dispose();
		}
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testResolveScreenAnchorClampingAndScaling() {
		Point unpacked = Win32SystemMenuBridge.unpackScreenPoint((42L << 16) | 640L);
		A.assertEquals("unpacks positive screen coordinates", new Point(640, 42), unpacked);
		Point negative = Win32SystemMenuBridge.unpackScreenPoint(((-12L & 0xFFFFL) << 16) | (-300L & 0xFFFFL));
		A.assertEquals("unpacks signed multi-monitor negative coordinates", new Point(-300, -12), negative);
		Point scaled = SetWindowTitleAction.scalePhysicalScreenPoint(new Point(1500, 30), 1.5, 1.5);
		A.assertEquals("scales physical pixels by DPI factor", new Point(1000, 20), scaled);
		Point secondaryScaled = SetWindowTitleAction.scalePhysicalScreenPoint(new Point(2220, 30), 1920, 0, 1.5, 1.5);
		A.assertEquals("scales secondary monitor coordinates relative to monitor origin", new Point(2120, 20), secondaryScaled);
		Point clamped = SetWindowTitleAction.clampToBounds(new Point(2500, -10), 1200, 800);
		A.assertEquals("clamps anchor coordinates inside root pane bounds", new Point(1199, 0), clamped);
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testWin32CaptionRightClickUipiAndForegroundActivation() {
		FakeWin32MenuApi api = new FakeWin32MenuApi();
		JFrame frame = new JFrame("caption-right-click-test");
		AtomicInteger sysCalls = new AtomicInteger();
		AtomicInteger captionCalls = new AtomicInteger();
		AtomicReference<Point> lastCaptionPoint = new AtomicReference<>();
		Disposable root = Disposer.newDisposable("win32-caption-test");
		try {
			boolean attached = Win32SystemMenuBridge.attach(
				frame,
				api,
				sysCalls::incrementAndGet,
				pt -> {
					captionCalls.incrementAndGet();
					lastCaptionPoint.set(pt);
				},
				Runnable::run,
				root
			);
			A.assertTrue("caption bridge attaches", attached);
			A.assertEquals("registers WM_SYSCOMMAND through UIPI filter", List.of(Win32SystemMenuBridge.WM_SYSCOMMAND), api.allowedUipiMessages);
			long downRes = api.installedHandler.onMessage(api.hwnd, Win32SystemMenuBridge.WM_NCRBUTTONDOWN, Win32SystemMenuBridge.HTCAPTION, (18L << 16) | 520L);
			A.assertEquals("WM_NCRBUTTONDOWN on HTCAPTION returns 0", 0L, downRes);
			A.assertEquals("WM_NCRBUTTONDOWN on HTCAPTION not forwarded", 0, api.forwardedMessages.size());
			A.assertEquals("WM_NCRBUTTONDOWN does not open popup early", 0, captionCalls.get());
			long upRes = api.installedHandler.onMessage(api.hwnd, Win32SystemMenuBridge.WM_NCRBUTTONUP, Win32SystemMenuBridge.HTCAPTION, (18L << 16) | 520L);
			A.assertEquals("WM_NCRBUTTONUP on HTCAPTION returns 0", 0L, upRes);
			A.assertEquals("WM_NCRBUTTONUP on HTCAPTION triggers rename popup once", 1, captionCalls.get());
			A.assertEquals("WM_NCRBUTTONUP passes unpacked screen point", new Point(520, 18), lastCaptionPoint.get());
			A.assertEquals("WM_NCRBUTTONUP brings window to foreground", 1, api.foregroundActivations.get());
			long sysMenuUp = api.installedHandler.onMessage(api.hwnd, Win32SystemMenuBridge.WM_NCRBUTTONUP, 3L, (18L << 16) | 12L);
			A.assertEquals("WM_NCRBUTTONUP on HTSYSMENU forwards to prevProc", 77L, sysMenuUp);
			A.assertEquals("WM_NCRBUTTONUP on HTSYSMENU does not trigger rename", 1, captionCalls.get());
			long sysCmdRes = api.installedHandler.onMessage(api.hwnd, Win32SystemMenuBridge.WM_SYSCOMMAND, Win32SystemMenuBridge.MENU_ITEM_ID, 0L);
			A.assertEquals("WM_SYSCOMMAND match returns 0", 0L, sysCmdRes);
			A.assertEquals("WM_SYSCOMMAND match fires callback", 1, sysCalls.get());
			A.assertEquals("WM_SYSCOMMAND brings window to foreground", 2, api.foregroundActivations.get());
		}
		finally {
			Disposer.dispose(root);
			frame.dispose();
		}
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#main(String[])}
	 */
	private static void testWin32SystemMenuBridgeLifecycleAndCommandFiltering() {
		FakeWin32MenuApi api = new FakeWin32MenuApi();
		JFrame frame = new JFrame("test-win32");
		AtomicInteger renameCalls = new AtomicInteger();
		Disposable root = Disposer.newDisposable("win32-bridge-test");
		try {
			boolean attached = Win32SystemMenuBridge.attach(frame, api, renameCalls::incrementAndGet, Runnable::run, root);
			A.assertTrue("bridge attaches cleanly with fake API", attached);
			A.assertEquals("appends separator and menu item", List.of("SEP:" + Win32SystemMenuBridge.MENU_SEPARATOR_ID, "ITEM:" + Win32SystemMenuBridge.MENU_ITEM_ID + ":" + Win32SystemMenuBridge.MENU_ITEM_LABEL), api.menuOps);
			A.assertTrue("installs WndProc subclass", null != api.installedHandler);
			long resMatch = api.installedHandler.onMessage(api.hwnd, Win32SystemMenuBridge.WM_SYSCOMMAND, Win32SystemMenuBridge.MENU_ITEM_ID, 0L);
			A.assertEquals("matching WM_SYSCOMMAND returns 0", 0L, resMatch);
			A.assertEquals("matching WM_SYSCOMMAND invokes rename callback", 1, renameCalls.get());
			A.assertEquals("matching WM_SYSCOMMAND does not forward to prev WndProc", 0, api.forwardedMessages.size());
			long resMasked = api.installedHandler.onMessage(api.hwnd, Win32SystemMenuBridge.WM_SYSCOMMAND, Win32SystemMenuBridge.MENU_ITEM_ID | 0x0005L, 0L);
			A.assertEquals("low-4-bit masked WM_SYSCOMMAND returns 0", 0L, resMasked);
			A.assertEquals("masked WM_SYSCOMMAND invokes rename callback", 2, renameCalls.get());
			long resMinimize = api.installedHandler.onMessage(api.hwnd, Win32SystemMenuBridge.WM_SYSCOMMAND, 0xF020L, 0L);
			A.assertEquals("SC_MINIMIZE forwards and returns prev result", 77L, resMinimize);
			A.assertEquals("SC_MINIMIZE does not trigger rename", 2, renameCalls.get());
			A.assertEquals("SC_MINIMIZE forwarded once", 1, api.forwardedMessages.size());
			long resPaint = api.installedHandler.onMessage(api.hwnd, 0x000F, 0L, 0L);
			A.assertEquals("WM_PAINT forwards", 77L, resPaint);
			A.assertEquals("WM_PAINT forwarded", 2, api.forwardedMessages.size());
			Disposer.dispose(root);
			A.assertTrue("dispose restores previous WndProc when still top of chain", api.restoredWndProc.get());
			A.assertEquals("dispose deletes item and separator", List.of(Win32SystemMenuBridge.MENU_ITEM_ID, Win32SystemMenuBridge.MENU_SEPARATOR_ID), api.deletedMenuIds);
		}
		finally {
			Disposer.dispose(root);
			frame.dispose();
		}
		FakeWin32MenuApi chainedApi = new FakeWin32MenuApi();
		JFrame chainedFrame = new JFrame("chained-win32");
		AtomicInteger chainedCalls = new AtomicInteger();
		Disposable chainedRoot = Disposer.newDisposable("win32-chained-test");
		try {
			A.assertTrue("chained bridge attaches", Win32SystemMenuBridge.attach(chainedFrame, chainedApi, chainedCalls::incrementAndGet, Runnable::run, chainedRoot));
			chainedApi.currentWndProc = 9999L;
			Disposer.dispose(chainedRoot);
			A.assertTrue("does not overwrite newer foreign WndProc hook on dispose", !chainedApi.restoredWndProc.get());
			long afterDispose = chainedApi.installedHandler.onMessage(chainedApi.hwnd, Win32SystemMenuBridge.WM_SYSCOMMAND, Win32SystemMenuBridge.MENU_ITEM_ID, 0L);
			A.assertEquals("deactivated handler forwards WM_SYSCOMMAND to prevProc", 77L, afterDispose);
			A.assertEquals("deactivated handler does not fire rename", 0, chainedCalls.get());
		}
		finally {
			Disposer.dispose(chainedRoot);
			chainedFrame.dispose();
		}
		FakeWin32MenuApi nullHandleApi = new FakeWin32MenuApi();
		nullHandleApi.hwnd = 0L;
		JFrame nullFrame = new JFrame("null-handle");
		Disposable nullRoot = Disposer.newDisposable("win32-null-test");
		try {
			A.assertTrue("null HWND fails gracefully without throwing", !Win32SystemMenuBridge.attach(nullFrame, nullHandleApi, () -> {}, Runnable::run, nullRoot));
		}
		finally {
			Disposer.dispose(nullRoot);
			nullFrame.dispose();
		}
	}
	private static final class FakeWin32MenuApi implements Win32SystemMenuBridge.NativeWin32MenuApi {
		long hwnd = 1001L;
		long hmenu = 2002L;
		long prevWndProc = 3003L;
		long installedWndProc = 4004L;
		long currentWndProc = 3003L;
		final List<Integer> allowedUipiMessages = new ArrayList<>();
		final List<String> menuOps = new ArrayList<>();
		final List<Integer> deletedMenuIds = new ArrayList<>();
		final List<Integer> forwardedMessages = new ArrayList<>();
		final AtomicInteger foregroundActivations = new AtomicInteger();
		final AtomicBoolean restoredWndProc = new AtomicBoolean();
		boolean dispatchDuringInstall = false;
		long duringInstallResult = -1L;
		boolean restoreSucceeds = true;
		@Nullable Object installedCallbackRef;
		@Nullable Win32SystemMenuBridge.WndProcMessageHandler installedHandler;
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#allowWindowMessage(long, int)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#allowWindowMessage(long, int)
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuItem(long, int, String)
		 */
		@Override
		public boolean allowWindowMessage(long windowHandle, int msg) {
			allowedUipiMessages.add(msg);
			return true;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuItem(long, int, String)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuItem(long, int, String)
		 */
		@Override
		public boolean appendMenuItem(long menuHandle, int commandId, @NotNull String label) {
			menuOps.add("ITEM:" + commandId + ":" + label);
			return true;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuSeparator(long, int)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#appendMenuSeparator(long, int)
		 */
		@Override
		public boolean appendMenuSeparator(long menuHandle, int commandId) {
			menuOps.add("SEP:" + commandId);
			return true;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#bringWindowToForeground(long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#bringWindowToForeground(long)
		 */
		@Override
		public void bringWindowToForeground(long windowHandle) {
			foregroundActivations.incrementAndGet();
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#callWindowProc(long, long, int, long, long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#callWindowProc(long, long, int, long, long)
		 */
		@Override
		public long callWindowProc(long prevProc, long windowHandle, int msg, long wParam, long lParam) {
			forwardedMessages.add(msg);
			return 77L;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#deleteMenuItem(long, int)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#deleteMenuItem(long, int)
		 */
		@Override
		public void deleteMenuItem(long menuHandle, int commandId) {
			deletedMenuIds.add(commandId);
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#getCurrentWindowProc(long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#getCurrentWindowProc(long)
		 */
		@Override
		public long getCurrentWindowProc(long windowHandle) {
			return currentWndProc;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#getSystemMenu(long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#getSystemMenu(long)
		 */
		@Override
		public long getSystemMenu(long windowHandle) {
			return hmenu;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#getWindowHandle(JFrame)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#getWindowHandle(JFrame)
		 */
		@Override
		public long getWindowHandle(@NotNull JFrame frame) {
			return hwnd;
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#installWindowProc(long, WndProcMessageHandler)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#installWindowProc(long, Win32SystemMenuBridge.WndProcMessageHandler)
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#installWindowProc(long, WndProcMessageHandler)
		 */
		@Override
		public @Nullable Win32SystemMenuBridge.InstalledWndProc installWindowProc(
			long windowHandle,
			@NotNull Win32SystemMenuBridge.WndProcMessageHandler handler
		) {
			installedHandler = handler;
			installedCallbackRef = handler;
			currentWndProc = installedWndProc;
			if (dispatchDuringInstall) {
				duringInstallResult = handler.onMessage(windowHandle, 0x000F, 0L, 0L);
			}
			return new Win32SystemMenuBridge.InstalledWndProc(prevWndProc, installedWndProc, handler);
		}
		/**
		 * - @used-by {@link Win32SystemMenuBridge.NativeWin32MenuApi#restoreWindowProc(long, long)}
		 * @see Win32SystemMenuBridge.NativeWin32MenuApi#restoreWindowProc(long, long)
		 */
		@Override
		public boolean restoreWindowProc(long windowHandle, long previousProc) {
			boolean r = restoreSucceeds;
			if (r) {
				restoredWndProc.set(true);
				currentWndProc = previousProc;
			}
			return r;
		}
	}
	private static final class SimpleCustomDecorationPathComponent extends JPanel {
		private static final long serialVersionUID = 1L;
	}
}
