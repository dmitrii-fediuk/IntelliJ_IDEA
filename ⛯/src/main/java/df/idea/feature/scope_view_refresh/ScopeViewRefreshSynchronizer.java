// 2026-12-18 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.scope_view_refresh;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.event.TreeModelEvent;
import javax.swing.event.TreeModelListener;
import javax.swing.tree.TreePath;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-18
// "Synchronize ScopeViewTreeModel single-root invalidation with ProjectFileTreeModel":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/14
final class ScopeViewRefreshSynchronizer implements TreeModelListener {
	private static final Map<Object, ScopeViewRefreshSynchronizer> ATTACHED = Collections.synchronizedMap(
		new WeakHashMap<>()
	);
	private final ScopeViewModelAdapter adapter;
	private final AtomicBoolean healing = new AtomicBoolean(false);
	private final WeakReference<Object> modelRef;
	private volatile @Nullable Object scopePane;
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#getOrCreateSynchronizer(Object, Object, ScopeViewModelAdapter)}
	 */
	private ScopeViewRefreshSynchronizer(
		@NotNull Object model,
		@NotNull Object scopePane,
		@NotNull ScopeViewModelAdapter adapter
	) {
		this.modelRef = new WeakReference<>(model);
		this.scopePane = scopePane;
		this.adapter = adapter;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshService#trackPane(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testAttachIsIdempotentAndSkipsNullOrUnsupportedPane()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testClearsSingleRootChildrenValidOnGroupStructureChanged()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testHealsWedgedSubtreeWhereChildrenValidOverInvalidFileNode()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testLeavesNonSingleRootGroupAndPlainFileNodesUntouched()}
	 */
	static boolean attachOrHeal(@Nullable Object scopePane, @Nullable ScopeViewModelAdapter adapter) {
		boolean r = false;
		if (null != scopePane && null != adapter) {
			Object model = adapter.getTreeModel(scopePane);
			if (adapter.isScopeTreeModel(model)) {
				ScopeViewRefreshSynchronizer sync = getOrCreateSynchronizer(model, scopePane, adapter);
				if (null != sync) {
					Object invoker = adapter.getInvoker(model);
					if (null != invoker) {
						adapter.invokeOnModelThread(invoker, sync::healModel);
					}
					else {
						sync.healModel();
					}
					r = true;
				}
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#treeStructureChanged(TreeModelEvent)}
	 */
	private static boolean clearChildrenValidIfBackingInvalid(
		@NotNull Object node,
		@NotNull ScopeViewModelAdapter adapter
	) {
		boolean r = false;
		if (adapter.isTreeNode(node) && adapter.isChildrenValid(node)) {
			Object backingFileNode = adapter.getBackingFileNode(node);
			if (null != backingFileNode && !adapter.isBackingFileNodeValid(backingFileNode)) {
				adapter.setChildrenValid(node, false);
				r = true;
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#treeStructureChanged(TreeModelEvent)}
	 */
	private static boolean clearGroupSingleRootValid(
		@Nullable Object node,
		@NotNull ScopeViewModelAdapter adapter
	) {
		boolean r = false;
		if (adapter.isGroupNode(node)) {
			Object singleRoot = adapter.getGroupSingleRoot(node);
			if (null != singleRoot && adapter.isChildrenValid(singleRoot)) {
				adapter.setChildrenValid(singleRoot, false);
				r = true;
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#collectReachableNodes(Object, ScopeViewModelAdapter)}
	 */
	private static Map<Object, Object> collectNodes(
		@NotNull Object startNode,
		@NotNull ScopeViewModelAdapter adapter
	) {
		Map<Object, Object> parentByNode = new IdentityHashMap<>();
		ArrayDeque<Object> queue = new ArrayDeque<>();
		parentByNode.put(startNode, startNode);
		queue.add(startNode);
		while (!queue.isEmpty()) {
			Object current = queue.removeFirst();
			enqueueIfUnvisited(adapter.getCachedChildren(current), current, parentByNode, queue);
			if (adapter.isGroupNode(current)) {
				Object singleRoot = adapter.getGroupSingleRoot(current);
				if (null != singleRoot && !parentByNode.containsKey(singleRoot)) {
					parentByNode.put(singleRoot, current);
					queue.add(singleRoot);
				}
			}
			enqueueIfUnvisited(adapter.getProjectRoots(current), current, parentByNode, queue);
		}
		return parentByNode;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 */
	private static Map<Object, Object> collectReachableNodes(
		@NotNull Object model,
		@NotNull ScopeViewModelAdapter adapter
	) {
		Map<Object, Object> r = new IdentityHashMap<>();
		Object projectRoot = adapter.getProjectRootNode(model);
		if (null != projectRoot) {
			r = collectNodes(projectRoot, adapter);
		}
		return r;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshService#dispose()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testAttachIsIdempotentAndSkipsNullOrUnsupportedPane()}
	 */
	static boolean detach(@Nullable Object model, @Nullable ScopeViewModelAdapter adapter) {
		boolean r = false;
		if (null != model && null != adapter && adapter.isScopeTreeModel(model)) {
			ScopeViewRefreshSynchronizer removed = ATTACHED.remove(model);
			if (null != removed) {
				adapter.removeTreeModelListener(model, removed);
				removed.scopePane = null;
				r = true;
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#collectNodes(Object, ScopeViewModelAdapter)}
	 */
	private static void enqueueIfUnvisited(
		@Nullable Collection<?> candidates,
		@NotNull Object parent,
		@NotNull Map<Object, Object> parentByNode,
		@NotNull ArrayDeque<Object> queue
	) {
		if (null != candidates) {
			for (Object child : candidates) {
				if (null != child && !parentByNode.containsKey(child)) {
					parentByNode.put(child, parent);
					queue.add(child);
				}
			}
		}
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#attachOrHeal(Object, ScopeViewModelAdapter)}
	 */
	private static @Nullable ScopeViewRefreshSynchronizer getOrCreateSynchronizer(
		@NotNull Object model,
		@NotNull Object scopePane,
		@NotNull ScopeViewModelAdapter adapter
	) {
		ScopeViewRefreshSynchronizer r;
		synchronized (ATTACHED) {
			ScopeViewRefreshSynchronizer existing = ATTACHED.get(model);
			if (null != existing) {
				existing.scopePane = scopePane;
				r = existing;
			}
			else {
				ScopeViewRefreshSynchronizer created = new ScopeViewRefreshSynchronizer(model, scopePane, adapter);
				adapter.addTreeModelListener(model, created);
				ATTACHED.put(model, created);
				r = created;
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizer#attachOrHeal(Object, ScopeViewModelAdapter)}
	 */
	private void healModel() {
		Object model = modelRef.get();
		if (null != model && healing.compareAndSet(false, true)) {
			try {
				Map<Object, Object> parentByNode = collectReachableNodes(model, adapter);
				Set<Object> clearedNodes = Collections.newSetFromMap(new IdentityHashMap<>());
				boolean healedAny = false;
				for (Object node : parentByNode.keySet()) {
					if (clearChildrenValidIfBackingInvalid(node, adapter)) {
						clearedNodes.add(node);
						healedAny = true;
					}
				}
				for (Object node : parentByNode.keySet()) {
					if (adapter.isGroupNode(node)) {
						Object singleRoot = adapter.getGroupSingleRoot(node);
						if (!adapter.isChildrenValid(node)) {
							if (clearGroupSingleRootValid(node, adapter)) {
								healedAny = true;
							}
						}
						else if (null != singleRoot && clearedNodes.contains(singleRoot)) {
							adapter.setChildrenValid(node, false);
							healedAny = true;
						}
					}
				}
				if (healedAny) {
					Object pane = scopePane;
					if (null != pane) {
						adapter.updatePaneFromRoot(pane);
					}
					else {
						adapter.invalidateAll(model);
					}
				}
			}
			finally {
				healing.set(false);
			}
		}
	}
	/**
	 * - @used-by {@link TreeModelListener#treeNodesChanged(TreeModelEvent)}
	 * @see TreeModelListener#treeNodesChanged(TreeModelEvent)
	 */
	@Override
	public void treeNodesChanged(TreeModelEvent e) {
	}
	/**
	 * - @used-by {@link TreeModelListener#treeNodesInserted(TreeModelEvent)}
	 * @see TreeModelListener#treeNodesInserted(TreeModelEvent)
	 */
	@Override
	public void treeNodesInserted(TreeModelEvent e) {
	}
	/**
	 * - @used-by {@link TreeModelListener#treeNodesRemoved(TreeModelEvent)}
	 * @see TreeModelListener#treeNodesRemoved(TreeModelEvent)
	 */
	@Override
	public void treeNodesRemoved(TreeModelEvent e) {
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeTreeModel#fireStructureChanged(TreePath)}
	 * - @used-by {@link TreeModelListener#treeStructureChanged(TreeModelEvent)}
	 * @see TreeModelListener#treeStructureChanged(TreeModelEvent)
	 */
	@Override
	public void treeStructureChanged(TreeModelEvent e) {
		if (!healing.get()) {
			TreePath path = null != e ? e.getTreePath() : null;
			Object target = null != path ? path.getLastPathComponent() : null;
			if (adapter.isGroupNode(target)) {
				Object singleRoot = adapter.getGroupSingleRoot(target);
				clearGroupSingleRootValid(target, adapter);
				if (null != singleRoot) {
					clearChildrenValidIfBackingInvalid(singleRoot, adapter);
				}
			}
			else if (null != target) {
				clearChildrenValidIfBackingInvalid(target, adapter);
			}
		}
	}
}
