// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.ProjectActivity;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.wm.WindowManager;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import javax.swing.JFrame;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add interactive window title triggers and rename popup action":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/10
public final class WindowTitleStartupActivity implements ProjectActivity {
	private static final Set<JFrame> ATTACHED_CONTROLLERS = Collections.synchronizedSet(
		Collections.newSetFromMap(new IdentityHashMap<>())
	);
	private static final Set<JFrame> ATTACHED_HEADERS = Collections.synchronizedSet(
		Collections.newSetFromMap(new IdentityHashMap<>())
	);
	private static final Set<JFrame> ATTACHED_WIN32 = Collections.synchronizedSet(
		Collections.newSetFromMap(new IdentityHashMap<>())
	);
	private static final Logger LOG = Logger.getInstance(WindowTitleStartupActivity.class);
	/**
	 * - @used-by META-INF/plugin.xml
	 */
	public WindowTitleStartupActivity() {}
	/**
	 * - @used-by {@link WindowTitleStartupActivity#execute(Project, Continuation)}
	 */
	private static void attachProjectFrame(@NotNull Project project) {
		if (!project.isDisposed()) {
			try {
				JFrame frame = WindowManager.getInstance().getFrame(project);
				if (null != frame) {
					ensureAttached(project, frame);
				}
			}
			catch (LinkageError | RuntimeException e) {
				LOG.warn("Failed to attach custom window title hooks to project frame", e);
			}
		}
	}
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 * - @used-by {@link WindowTitleStartupActivity#attachProjectFrame(Project)}
	 */
	static void ensureAttached(@NotNull Project project, @NotNull JFrame frame) {
		if (!project.isDisposed()) {
			CustomTitleProjectService service = CustomTitleProjectService.getInstance(project);
			if (null != service) {
				if (ATTACHED_CONTROLLERS.add(frame)) {
					Disposer.register(service, () -> ATTACHED_CONTROLLERS.remove(frame));
					WindowTitleFrameController.attachForProject(project, frame, service, service);
				}
				if (ATTACHED_HEADERS.add(frame)) {
					Disposer.register(service, () -> ATTACHED_HEADERS.remove(frame));
					WindowHeaderTitleMouseAdapter.attachToFrame(
						frame,
						(component, point) -> SetWindowTitleAction.showRenamePopup(project, frame, component, point),
						service
					);
				}
				// 2026-12-14
				// "Handle Win32 caption right-clicks and elevated taskbar activation in window_title":
				// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/13
				if (frame.isDisplayable() && ATTACHED_WIN32.add(frame)) {
					if (Win32SystemMenuBridge.attachIfSupported(
						frame,
						() -> SetWindowTitleAction.showRenamePopup(project, frame, null, null),
						screenPoint -> SetWindowTitleAction.showRenamePopupAtScreenPoint(project, frame, screenPoint),
						service
					)) {
						Disposer.register(service, () -> ATTACHED_WIN32.remove(frame));
					}
					else {
						ATTACHED_WIN32.remove(frame);
					}
				}
			}
		}
	}
	/**
	 * - @used-by META-INF/plugin.xml
	 * - @used-by {@link ProjectActivity#execute(Project, Continuation)}
	 * @see ProjectActivity#execute(Project, Continuation)
	 */
	@Override
	public @Nullable Object execute(
		@NotNull Project project,
		@NotNull Continuation<? super Unit> continuation
	) {
		if (!project.isDisposed() && !project.isDefault()) {
			ApplicationManager.getApplication().invokeLater(
				() -> attachProjectFrame(project),
				project.getDisposed()
			);
		}
		return Unit.INSTANCE;
	}
}
