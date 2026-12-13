// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.Disposer;
import df.idea.support.Assertions;
import java.awt.Component;
import java.awt.Point;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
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
	public static void main(String[] args) {
		testHeaderMouseAdapterTriggersAndTracksDynamicComponents();
		testAwtFrameAdapterMatchesHeaderTitleWithoutContainerListeners();
		testWin32SystemMenuBridgeLifecycleAndCommandFiltering();
		testWin32BridgeRacePreseededPrevProcAndFailedRestoreRetention();
		testSetWindowTitleInputFieldCommitAndReset();
		System.out.println("WINDOW_TITLE_UI_TESTS_PASSED=" + A.passedCount() + " assertions");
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
		final List<String> menuOps = new ArrayList<>();
		final List<Integer> deletedMenuIds = new ArrayList<>();
		final List<Integer> forwardedMessages = new ArrayList<>();
		final AtomicBoolean restoredWndProc = new AtomicBoolean();
		boolean dispatchDuringInstall = false;
		long duringInstallResult = -1L;
		boolean restoreSucceeds = true;
		@Nullable Object installedCallbackRef;
		@Nullable Win32SystemMenuBridge.WndProcMessageHandler installedHandler;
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
