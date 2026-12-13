// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.wm.WindowManager;
import com.intellij.ui.awt.RelativePoint;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.JBUI;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Frame;
import java.awt.GraphicsConfiguration;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.awt.geom.AffineTransform;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add interactive window title triggers and rename popup action":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/10
public final class SetWindowTitleAction extends DumbAwareAction {
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	private static final Map<JFrame, Runnable> ACTIVE_POPUPS = new IdentityHashMap<>();
	private static final int HEADER_BAND_MAX_Y = 80;
	private static final int INPUT_COLUMNS = 28;
	private static final String PLACEHOLDER = "Custom window title (empty to reset)";
	private static final String POPUP_TITLE = "Set Window Title";
	/**
	 * - @used-by META-INF/plugin.xml
	 */
	public SetWindowTitleAction() {}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 * - @used-by {@link WindowTitleUiTest#testPostFocusDeactivationGuardCancelsHeavyweightPopupOnExternalFocusLoss()}
	 */
	static @NotNull Runnable attachPostFocusDeactivationGuard(
		@NotNull JTextField field,
		@NotNull Window fallbackWindow,
		@NotNull Runnable onDeactivate
	) {
		Window ancestor = SwingUtilities.getWindowAncestor(field);
		Window targetWindow = null != ancestor ? ancestor : fallbackWindow;
		AtomicBoolean fieldFocused = new AtomicBoolean(field.isFocusOwner());
		FocusListener focusListener = new FocusAdapter() {
			/**
			 * - @used-by {@link SetWindowTitleAction#attachPostFocusDeactivationGuard(JTextField, Window, Runnable)}
			 * - @used-by {@link WindowTitleUiTest#testPostFocusDeactivationGuardCancelsHeavyweightPopupOnExternalFocusLoss()}
			 * @see FocusAdapter#focusGained(FocusEvent)
			 */
			@Override
			public void focusGained(@NotNull FocusEvent event) {
				fieldFocused.set(true);
			}
		};
		WindowFocusListener deactivationListener = new WindowAdapter() {
			/**
			 * - @used-by {@link SetWindowTitleAction#attachPostFocusDeactivationGuard(JTextField, Window, Runnable)}
			 * - @used-by {@link WindowTitleUiTest#testPostFocusDeactivationGuardCancelsHeavyweightPopupOnExternalFocusLoss()}
			 * @see WindowAdapter#windowLostFocus(WindowEvent)
			 */
			@Override
			public void windowLostFocus(@NotNull WindowEvent event) {
				if (fieldFocused.get() && null == event.getOppositeWindow()) {
					onDeactivate.run();
				}
			}
		};
		field.addFocusListener(focusListener);
		targetWindow.addWindowFocusListener(deactivationListener);
		return () -> {
			field.removeFocusListener(focusListener);
			targetWindow.removeWindowFocusListener(deactivationListener);
		};
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 * - @used-by {@link WindowTitleUiTest#testActivePopupReplacementAndCleanup()}
	 */
	static void clearActivePopup(@NotNull JFrame frame, @NotNull Runnable cancelHandle) {
		if (cancelHandle == ACTIVE_POPUPS.get(frame)) {
			ACTIVE_POPUPS.remove(frame);
		}
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link SetWindowTitleAction#resolveRootPaneAnchor(JFrame, Point)}
	 * - @used-by {@link WindowTitleUiTest#testResolveScreenAnchorClampingAndScaling()}
	 */
	static @NotNull Point clampToBounds(@NotNull Point point, int width, int height) {
		int maxX = Math.max(0, width - 1);
		int maxY = Math.max(0, height - 1);
		int x = Math.max(0, Math.min(point.x, maxX));
		int y = Math.max(0, Math.min(point.y, maxY));
		return new Point(x, y);
	}
	/**
	 * - @used-by {@link SetWindowTitleAction#createInputField(String, Consumer)}
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 */
	private static <T extends JTextField> @NotNull T configureInputField(
		@NotNull T field,
		@Nullable String initialTitle,
		@NotNull Consumer<String> onCommit
	) {
		field.setText(null != initialTitle ? initialTitle : "");
		field.selectAll();
		field.addActionListener(event -> onCommit.accept(field.getText()));
		return field;
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#testSetWindowTitleInputFieldCommitAndReset()}
	 */
	static @NotNull JTextField createInputField(
		@Nullable String initialTitle,
		@NotNull Consumer<String> onCommit
	) {
		return configureInputField(new JTextField(INPUT_COLUMNS), initialTitle, onCommit);
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 * - @used-by {@link WindowTitleUiTest#testActivePopupReplacementAndCleanup()}
	 */
	static void registerActivePopup(@NotNull JFrame frame, @NotNull Runnable cancelHandle) {
		Runnable prior = ACTIVE_POPUPS.put(frame, cancelHandle);
		if (null != prior && prior != cancelHandle) {
			prior.run();
		}
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupAtScreenPoint(Project, JFrame, Point)}
	 */
	private static @Nullable Point resolveRootPaneAnchor(@NotNull JFrame frame, @NotNull Point physicalScreenPoint) {
		Point r = null;
		JRootPane rootPane = frame.getRootPane();
		if (null != rootPane && rootPane.isShowing()) {
			PointerInfo pointerInfo = MouseInfo.getPointerInfo();
			if (null != pointerInfo && null != pointerInfo.getLocation()) {
				Point mouseLocal = new Point(pointerInfo.getLocation());
				SwingUtilities.convertPointFromScreen(mouseLocal, rootPane);
				if (0 <= mouseLocal.x && mouseLocal.x < rootPane.getWidth()
					&& 0 <= mouseLocal.y && mouseLocal.y <= HEADER_BAND_MAX_Y) {
					r = clampToBounds(mouseLocal, rootPane.getWidth(), rootPane.getHeight());
				}
			}
			if (null == r) {
				double scaleX = 1.0;
				double scaleY = 1.0;
				int originX = 0;
				int originY = 0;
				GraphicsConfiguration gc = frame.getGraphicsConfiguration();
				if (null != gc) {
					Rectangle bounds = gc.getBounds();
					if (null != bounds) {
						originX = bounds.x;
						originY = bounds.y;
					}
					AffineTransform tx = gc.getDefaultTransform();
					if (null != tx) {
						scaleX = tx.getScaleX();
						scaleY = tx.getScaleY();
					}
				}
				Point scaled = scalePhysicalScreenPoint(physicalScreenPoint, originX, originY, scaleX, scaleY);
				SwingUtilities.convertPointFromScreen(scaled, rootPane);
				r = clampToBounds(scaled, rootPane.getWidth(), rootPane.getHeight());
			}
		}
		return r;
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link SetWindowTitleAction#resolveRootPaneAnchor(JFrame, Point)}
	 * - @used-by {@link SetWindowTitleAction#scalePhysicalScreenPoint(Point, double, double)}
	 * - @used-by {@link WindowTitleUiTest#testResolveScreenAnchorClampingAndScaling()}
	 */
	static @NotNull Point scalePhysicalScreenPoint(
		@NotNull Point physicalPoint,
		int originX,
		int originY,
		double scaleX,
		double scaleY
	) {
		double sx = 0.0 < scaleX ? scaleX : 1.0;
		double sy = 0.0 < scaleY ? scaleY : 1.0;
		int x = originX + (int) Math.round((physicalPoint.x - originX) / sx);
		int y = originY + (int) Math.round((physicalPoint.y - originY) / sy);
		return new Point(x, y);
	}
	/**
	 * - @used-by {@link WindowTitleUiTest#testResolveScreenAnchorClampingAndScaling()}
	 */
	static @NotNull Point scalePhysicalScreenPoint(@NotNull Point physicalPoint, double scaleX, double scaleY) {
		return scalePhysicalScreenPoint(physicalPoint, 0, 0, scaleX, scaleY);
	}
	/**
	 * - @used-by {@link SetWindowTitleAction#actionPerformed(AnActionEvent)}
	 * - @used-by {@link WindowTitleStartupActivity#ensureAttached(Project, JFrame)}
	 */
	static void showRenamePopup(
		@NotNull Project project,
		@NotNull JFrame frame,
		@Nullable Component anchorComponent,
		@Nullable Point anchorPoint
	) {
		if (!project.isDisposed()) {
			if (SwingUtilities.isEventDispatchThread()) {
				showRenamePopupOnEdt(project, frame, anchorComponent, anchorPoint);
			}
			else {
				SwingUtilities.invokeLater(() -> showRenamePopupOnEdt(project, frame, anchorComponent, anchorPoint));
			}
		}
	}
	// 2026-12-14
	// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
	// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
	/**
	 * - @used-by {@link WindowTitleStartupActivity#ensureAttached(Project, JFrame)}
	 */
	static void showRenamePopupAtScreenPoint(
		@NotNull Project project,
		@NotNull JFrame frame,
		@NotNull Point physicalScreenPoint
	) {
		if (!project.isDisposed()) {
			Runnable openTask = () -> {
				JRootPane rootPane = frame.getRootPane();
				Point localAnchor = resolveRootPaneAnchor(frame, physicalScreenPoint);
				showRenamePopupOnEdt(project, frame, null != localAnchor ? rootPane : null, localAnchor);
			};
			if (SwingUtilities.isEventDispatchThread()) {
				openTask.run();
			}
			else {
				SwingUtilities.invokeLater(openTask);
			}
		}
	}
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopup(Project, JFrame, Component, Point)}
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupAtScreenPoint(Project, JFrame, Point)}
	 */
	private static void showRenamePopupOnEdt(
		@NotNull Project project,
		@NotNull JFrame frame,
		@Nullable Component anchorComponent,
		@Nullable Point anchorPoint
	) {
		if (!project.isDisposed()) {
			CustomTitleProjectService service = CustomTitleProjectService.getInstance(project);
			if (null != service) {
				WindowTitleStartupActivity.ensureAttached(project, frame);
				if (null == anchorComponent) {
					int extState = frame.getExtendedState();
					if (0 != (extState & Frame.ICONIFIED)) {
						frame.setExtendedState(extState & ~Frame.ICONIFIED);
					}
					frame.toFront();
					frame.requestFocus();
				}
				AtomicReference<JBPopup> popupRef = new AtomicReference<>();
				JBTextField field = configureInputField(new JBTextField(INPUT_COLUMNS), service.getCustomTitle(), value -> {
					service.setCustomTitle(value);
					JBPopup current = popupRef.get();
					if (null != current && !current.isDisposed()) {
						current.closeOk(null);
					}
				});
				field.getEmptyText().setText(PLACEHOLDER);
				JPanel panel = new JPanel(new BorderLayout());
				panel.setBorder(JBUI.Borders.empty(6, 8));
				panel.add(field, BorderLayout.CENTER);
				JBPopup popup = JBPopupFactory.getInstance()
					.createComponentPopupBuilder(panel, field)
					.setTitle(POPUP_TITLE)
					.setFocusable(true)
					.setRequestFocus(true)
					.setMovable(true)
					.setCancelOnClickOutside(true)
					// 2026-12-14
					// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
					// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
					.setCancelOnWindowDeactivation(false)
					.setCancelKeyEnabled(true)
					.createPopup();
				popupRef.set(popup);
				Runnable cancelHandle = () -> {
					if (!popup.isDisposed()) {
						popup.cancel();
					}
				};
				registerActivePopup(frame, cancelHandle);
				Disposer.register(popup, () -> clearActivePopup(frame, cancelHandle));
				if (null != anchorComponent && null != anchorPoint && anchorComponent.isShowing()) {
					popup.show(new RelativePoint(anchorComponent, anchorPoint));
				}
				else if (null != frame.getRootPane() && frame.getRootPane().isShowing()) {
					popup.showInCenterOf(frame.getRootPane());
				}
				else {
					popup.showCenteredInCurrentWindow(project);
				}
				Runnable guardCleanup = attachPostFocusDeactivationGuard(field, frame, cancelHandle);
				Disposer.register(popup, guardCleanup::run);
				SwingUtilities.invokeLater(() -> {
					if (!popup.isDisposed()) {
						field.requestFocusInWindow();
						field.selectAll();
					}
				});
			}
		}
	}
	/**
	 * - @used-by META-INF/plugin.xml
	 * - @used-by {@link DumbAwareAction#actionPerformed(AnActionEvent)}
	 * @see DumbAwareAction#actionPerformed(AnActionEvent)
	 * @see com.intellij.openapi.actionSystem.AnAction#actionPerformed(AnActionEvent)
	 */
	@Override
	public void actionPerformed(@NotNull AnActionEvent event) {
		Project project = event.getProject();
		if (null != project && !project.isDisposed()) {
			JFrame frame = WindowManager.getInstance().getFrame(project);
			if (null != frame) {
				showRenamePopup(project, frame, null, null);
			}
		}
	}
	/**
	 * - @used-by META-INF/plugin.xml
	 * - @used-by {@link DumbAwareAction#getActionUpdateThread()}
	 * @see DumbAwareAction#getActionUpdateThread()
	 * @see com.intellij.openapi.actionSystem.AnAction#getActionUpdateThread()
	 */
	@Override
	public @NotNull ActionUpdateThread getActionUpdateThread() {
		return ActionUpdateThread.BGT;
	}
	/**
	 * - @used-by META-INF/plugin.xml
	 * - @used-by {@link DumbAwareAction#update(AnActionEvent)}
	 * @see DumbAwareAction#update(AnActionEvent)
	 * @see com.intellij.openapi.actionSystem.AnAction#update(AnActionEvent)
	 */
	@Override
	public void update(@NotNull AnActionEvent event) {
		Project project = event.getProject();
		event.getPresentation().setEnabledAndVisible(null != project && !project.isDisposed());
	}
}
