// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.impl.FrameTitleBuilder;
import com.intellij.openapi.wm.impl.ProjectFrameHelper;
import java.beans.PropertyChangeListener;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.JFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add custom window title service and frame title-lock enforcement":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/9
public final class WindowTitleFrameController {
	private static final Logger LOG = Logger.getInstance(WindowTitleFrameController.class);
	private static final String TITLE_PROPERTY = "title";
	private final AtomicBoolean enforcing = new AtomicBoolean();
	private final JFrame frame;
	private final CustomTitleProjectService service;
	private final @Nullable Runnable defaultTitleRestorer;
	private volatile @Nullable String lastDefaultTitle;
	/**
	 * - @used-by {@link WindowTitleFrameController#attach(JFrame, CustomTitleProjectService, Runnable, Disposable)}
	 */
	private WindowTitleFrameController(
		@NotNull JFrame frame,
		@NotNull CustomTitleProjectService service,
		@Nullable Runnable defaultTitleRestorer
	) {
		this.frame = frame;
		this.service = service;
		this.defaultTitleRestorer = defaultTitleRestorer;
		this.lastDefaultTitle = frame.getTitle();
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleControllerEnforcesAndRestores()}
	 * - @used-by {@link WindowTitleFrameController#attachForProject(Project, JFrame, CustomTitleProjectService, Disposable)}
	 */
	public static @NotNull WindowTitleFrameController attach(
		@NotNull JFrame frame,
		@NotNull CustomTitleProjectService service,
		@Nullable Runnable defaultTitleRestorer,
		@NotNull Disposable parentDisposable
	) {
		WindowTitleFrameController controller = new WindowTitleFrameController(frame, service, defaultTitleRestorer);
		PropertyChangeListener listener = event -> controller.onFrameTitlePropertyChanged();
		frame.addPropertyChangeListener(TITLE_PROPERTY, listener);
		Disposer.register(parentDisposable, () -> frame.removePropertyChangeListener(TITLE_PROPERTY, listener));
		service.addTitleChangeListener(controller::onCustomTitleChanged, parentDisposable);
		String initialCustom = service.getCustomTitle();
		if (null != initialCustom) {
			controller.applyTitleSafely(initialCustom);
		}
		return controller;
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testAttachForProjectHandlesDisposedAndFallback()}
	 * - @used-by {@link WindowTitleStartupActivity#ensureAttached(Project, JFrame)}
	 */
	public static @NotNull WindowTitleFrameController attachForProject(
		@NotNull Project project,
		@NotNull JFrame frame,
		@NotNull CustomTitleProjectService service,
		@NotNull Disposable parentDisposable
	) {
		return attach(
			frame,
			service,
			() -> restoreProjectDefaultTitle(project, frame),
			parentDisposable
		);
	}
	/**
	 * - @used-by {@link WindowTitleFrameController#attach(JFrame, CustomTitleProjectService, Runnable, Disposable)}
	 * - @used-by {@link WindowTitleFrameController#onCustomTitleChanged()}
	 * - @used-by {@link WindowTitleFrameController#onFrameTitlePropertyChanged()}
	 */
	private void applyTitleSafely(@Nullable String target) {
		if (null != target && !target.equals(frame.getTitle()) && enforcing.compareAndSet(false, true)) {
			try {
				frame.setTitle(target);
			}
			finally {
				enforcing.set(false);
			}
		}
	}
	/**
	 * - @used-by {@link WindowTitleFrameController#attach(JFrame, CustomTitleProjectService, Runnable, Disposable)}
	 */
	private void onCustomTitleChanged() {
		String active = service.getCustomTitle();
		if (null != active) {
			applyTitleSafely(active);
		}
		else if (null != defaultTitleRestorer) {
			String before = frame.getTitle();
			defaultTitleRestorer.run();
			if (null != lastDefaultTitle && null != before && before.equals(frame.getTitle())) {
				applyTitleSafely(lastDefaultTitle);
			}
		}
		else {
			applyTitleSafely(lastDefaultTitle);
		}
	}
	/**
	 * - @used-by {@link WindowTitleFrameController#attach(JFrame, CustomTitleProjectService, Runnable, Disposable)}
	 */
	private void onFrameTitlePropertyChanged() {
		if (!enforcing.get()) {
			String active = service.getCustomTitle();
			if (null == active) {
				lastDefaultTitle = frame.getTitle();
			}
			else if (!active.equals(frame.getTitle())) {
				applyTitleSafely(active);
			}
		}
	}
	/**
	 * - @used-by {@link WindowTitleFrameController#attachForProject(Project, JFrame, CustomTitleProjectService, Disposable)}
	 */
	private static void restoreProjectDefaultTitle(@NotNull Project project, @NotNull JFrame frame) {
		if (!project.isDisposed()) {
			try {
				FrameTitleBuilder titleBuilder = FrameTitleBuilder.getInstance();
				String projectTitle = titleBuilder.getProjectTitle(project);
				String fileTitle = null;
				Path filePath = null;
				FileEditorManager editorManager = FileEditorManager.getInstance(project);
				VirtualFile[] selectedFiles = null != editorManager ? editorManager.getSelectedFiles() : VirtualFile.EMPTY_ARRAY;
				if (0 < selectedFiles.length && null != selectedFiles[0]) {
					VirtualFile selected = selectedFiles[0];
					fileTitle = titleBuilder.getFileTitle(project, selected);
					if (selected.isInLocalFileSystem()) {
						filePath = selected.toNioPath();
					}
				}
				ProjectFrameHelper helper = ProjectFrameHelper.getFrameHelper(frame);
				if (null != helper) {
					helper.setFileTitle(fileTitle, filePath);
				}
				else if (null != projectTitle && !projectTitle.isEmpty()) {
					String combined = null != fileTitle && !fileTitle.isEmpty()
						? projectTitle + " – " + fileTitle
						: projectTitle;
					frame.setTitle(combined);
				}
			}
			catch (LinkageError | RuntimeException e) {
				LOG.debug("Failed to recompute default project frame title", e);
			}
		}
	}
}
