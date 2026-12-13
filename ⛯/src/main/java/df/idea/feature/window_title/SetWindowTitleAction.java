// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.wm.WindowManager;
import com.intellij.ui.awt.RelativePoint;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.JBUI;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Frame;
import java.awt.Point;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add interactive window title triggers and rename popup action":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/10
public final class SetWindowTitleAction extends DumbAwareAction {
	private static final int INPUT_COLUMNS = 28;
	private static final String PLACEHOLDER = "Custom window title (empty to reset)";
	private static final String POPUP_TITLE = "Set Window Title";
	/**
	 * - @used-by META-INF/plugin.xml
	 */
	public SetWindowTitleAction() {}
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
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopup(Project, JFrame, Component, Point)}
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
					.setCancelOnWindowDeactivation(true)
					.setCancelKeyEnabled(true)
					.createPopup();
				popupRef.set(popup);
				if (null != anchorComponent && null != anchorPoint && anchorComponent.isShowing()) {
					popup.show(new RelativePoint(anchorComponent, anchorPoint));
				}
				else if (null != frame.getRootPane() && frame.getRootPane().isShowing()) {
					popup.showInCenterOf(frame.getRootPane());
				}
				else {
					popup.showCenteredInCurrentWindow(project);
				}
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
