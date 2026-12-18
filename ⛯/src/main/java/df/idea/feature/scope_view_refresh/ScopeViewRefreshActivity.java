// 2026-12-18 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.scope_view_refresh;
import com.intellij.ide.projectView.ProjectView;
import com.intellij.ide.projectView.impl.AbstractProjectViewPane;
import com.intellij.ide.projectView.impl.ProjectViewListener;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.ProjectActivity;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-18
// "Synchronize ScopeViewTreeModel single-root invalidation with ProjectFileTreeModel":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/14
public final class ScopeViewRefreshActivity implements ProjectActivity {
	private static final Logger LOG = Logger.getInstance(ScopeViewRefreshActivity.class);
	private static final String SCOPE_PANE_ID = "Scope";
	/**
	 * - @used-by META-INF/plugin.xml
	 */
	public ScopeViewRefreshActivity() {
	}
	/**
	 * - @used-by {@link ScopeViewRefreshActivity#attachOpenScopePanes(Project, ScopeViewModelAdapter, ScopeViewRefreshService)}
	 * - @used-by {@link ScopeViewRefreshActivity#execute(Project, Continuation)}
	 */
	private static void attachIfScopePane(
		@Nullable Object pane,
		@NotNull ScopeViewModelAdapter adapter,
		@NotNull ScopeViewRefreshService service
	) {
		try {
			service.trackPane(pane, adapter);
		}
		catch (LinkageError | RuntimeException e) {
			LOG.warn("Failed to synchronize ScopeViewTreeModel", e);
		}
	}
	/**
	 * - @used-by {@link ScopeViewRefreshActivity#execute(Project, Continuation)}
	 */
	private static void attachOpenScopePanes(
		@NotNull Project project,
		@NotNull ScopeViewModelAdapter adapter,
		@NotNull ScopeViewRefreshService service
	) {
		if (!project.isDisposed()) {
			try {
				ProjectView projectView = ProjectView.getInstance(project);
				if (null != projectView) {
					attachIfScopePane(projectView.getProjectViewPaneById(SCOPE_PANE_ID), adapter, service);
					attachIfScopePane(projectView.getCurrentProjectViewPane(), adapter, service);
				}
			}
			catch (LinkageError | RuntimeException e) {
				LOG.warn("Failed to inspect open ScopeViewPane", e);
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
			ScopeViewModelAdapter adapter = ScopeViewModelAdapter.bind();
			ScopeViewRefreshService service = ScopeViewRefreshService.forProject(project);
			if (null != adapter && null != service) {
				project.getMessageBus().connect(service).subscribe(
					ProjectViewListener.TOPIC,
					new ProjectViewListener() {
						/**
						 * - @used-by {@link ScopeViewRefreshActivity#execute(Project, Continuation)}
						 * @see ProjectViewListener#paneShown(AbstractProjectViewPane, AbstractProjectViewPane)
						 */
						@Override
						public void paneShown(
							@NotNull AbstractProjectViewPane current,
							@Nullable AbstractProjectViewPane previous
						) {
							attachIfScopePane(current, adapter, service);
						}
					}
				);
				Application app = ApplicationManager.getApplication();
				if (null != app) {
					app.invokeLater(() -> attachOpenScopePanes(project, adapter, service), project.getDisposed());
				}
			}
		}
		return Unit.INSTANCE;
	}
}
