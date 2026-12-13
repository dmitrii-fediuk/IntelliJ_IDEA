// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add custom window title service and frame title-lock enforcement":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/9
public final class CustomTitleProjectService implements Disposable {
	private static final Pattern LINE_BREAKS = Pattern.compile("[\\r\\n]+");
	private final AtomicReference<String> customTitle = new AtomicReference<>();
	private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
	/**
	 * - @used-by {@link CustomFrameTitleBuilder#lookupCustomTitle(Project)}
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 * - @used-by {@link WindowTitleFrameController#restoreProjectDefaultTitle(Project, JFrame)}
	 * - @used-by {@link WindowTitleStartupActivity#ensureAttached(Project, JFrame)}
	 * - @used-by {@link df.idea.feature.copy_reference.ExclusionAwareVirtualFileQualifiedNameProvider#getQualifiedName(Project, VirtualFile)}
	 * - @used-by {@link df.idea.feature.nested_project_root.NestedProjectRootCleanupActivity#execute(Project, Continuation)}
	 */
	public static @Nullable CustomTitleProjectService getInstance(@Nullable Project project) {
		CustomTitleProjectService r = null;
		if (null != project && !project.isDisposed()) {
			r = project.getService(CustomTitleProjectService.class);
		}
		return r;
	}
	/**
	 * - @used-by {@link CustomTitleProjectService#setCustomTitle(String)}
	 */
	public static @Nullable String normalizeTitle(@Nullable String raw) {
		String r = null;
		if (null != raw) {
			String collapsed = LINE_BREAKS.matcher(raw).replaceAll(" ").trim();
			if (!collapsed.isEmpty()) {
				r = collapsed;
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testServiceNormalizationAndReset()}
	 * - @used-by {@link WindowTitleFrameController#attach(JFrame, CustomTitleProjectService, Runnable, Disposable)}
	 */
	public void addTitleChangeListener(@NotNull Runnable listener, @NotNull Disposable parentDisposable) {
		listeners.add(listener);
		Disposer.register(parentDisposable, () -> listeners.remove(listener));
	}
	/**
	 * - @used-by {@link Disposable#dispose()}
	 * - @used-by {@link WindowTitleCoreTest#testAttachForProjectHandlesDisposedAndFallback()}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleControllerEnforcesAndRestores()}
	 * - @used-by {@link WindowTitleUiTest#testActivePopupReplacementAndCleanup()}
	 * - @used-by {@link WindowTitleUiTest#testAwtFrameAdapterMatchesHeaderTitleWithoutContainerListeners()}
	 * - @used-by {@link WindowTitleUiTest#testPostFocusDeactivationGuardCancelsHeavyweightPopupOnExternalFocusLoss()}
	 * - @used-by {@link WindowTitleUiTest#testWin32BridgeRacePreseededPrevProcAndFailedRestoreRetention()}
	 * - @used-by {@link WindowTitleUiTest#testWin32CaptionRightClickUipiAndForegroundActivation()}
	 * - @used-by {@link WindowTitleUiTest#testWin32SystemMenuBridgeLifecycleAndCommandFiltering()}
	 * @see Disposable#dispose()
	 */
	@Override
	public void dispose() {
		listeners.clear();
	}
	/**
	 * - @used-by {@link CustomFrameTitleBuilder#lookupCustomTitle(Project)}
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 * - @used-by {@link WindowTitleCoreTest#testServiceNormalizationAndReset()}
	 * - @used-by {@link WindowTitleFrameController#attach(JFrame, CustomTitleProjectService, Runnable, Disposable)}
	 * - @used-by {@link WindowTitleFrameController#onCustomTitleChanged()}
	 * - @used-by {@link WindowTitleFrameController#onFrameTitlePropertyChanged()}
	 * - @used-by {@link WindowTitleUiTest#testSetWindowTitleInputFieldCommitAndReset()}
	 */
	public @Nullable String getCustomTitle() {
		return customTitle.get();
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testServiceNormalizationAndReset()}
	 */
	public boolean hasCustomTitle() {
		return null != customTitle.get();
	}
	/**
	 * - @used-by {@link SetWindowTitleAction#showRenamePopupOnEdt(Project, JFrame, Component, Point)}
	 * - @used-by {@link WindowTitleCoreTest#testAttachForProjectHandlesDisposedAndFallback()}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleControllerEnforcesAndRestores()}
	 * - @used-by {@link WindowTitleCoreTest#testServiceNormalizationAndReset()}
	 * - @used-by {@link WindowTitleUiTest#testSetWindowTitleInputFieldCommitAndReset()}
	 */
	public void setCustomTitle(@Nullable String rawTitle) {
		String normalized = normalizeTitle(rawTitle);
		String previous = customTitle.getAndSet(normalized);
		if (!Objects.equals(previous, normalized)) {
			for (Runnable listener : listeners) {
				listener.run();
			}
		}
	}
}
