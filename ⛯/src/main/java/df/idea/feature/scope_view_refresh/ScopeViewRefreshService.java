// 2026-12-18 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.scope_view_refresh;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-18
// "Synchronize ScopeViewTreeModel single-root invalidation with ProjectFileTreeModel":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/14
@Service(Service.Level.PROJECT)
final class ScopeViewRefreshService implements Disposable {
	private final Set<Object> trackedModels = Collections.newSetFromMap(new IdentityHashMap<>());
	/**
	 * - @used-by {@link Disposable#dispose()}
	 * @see Disposable#dispose()
	 */
	@Override
	public void dispose() {
		List<Object> models;
		synchronized (trackedModels) {
			models = new ArrayList<>(trackedModels);
			trackedModels.clear();
		}
		ScopeViewModelAdapter adapter = ScopeViewModelAdapter.bind();
		if (null != adapter) {
			for (Object model : models) {
				ScopeViewRefreshSynchronizer.detach(model, adapter);
			}
		}
	}
	/**
	 * - @used-by {@link ScopeViewRefreshActivity#execute(Project, Continuation)}
	 */
	static @Nullable ScopeViewRefreshService forProject(@NotNull Project project) {
		ScopeViewRefreshService r = null;
		if (!project.isDisposed()) {
			r = project.getService(ScopeViewRefreshService.class);
		}
		return r;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshActivity#attachIfScopePane(Object, ScopeViewModelAdapter, ScopeViewRefreshService)}
	 */
	void trackPane(@Nullable Object scopePane, @NotNull ScopeViewModelAdapter adapter) {
		if (null != scopePane && ScopeViewRefreshSynchronizer.attachOrHeal(scopePane, adapter)) {
			Object model = adapter.getTreeModel(scopePane);
			if (null != model) {
				synchronized (trackedModels) {
					trackedModels.add(model);
				}
			}
		}
	}
}
