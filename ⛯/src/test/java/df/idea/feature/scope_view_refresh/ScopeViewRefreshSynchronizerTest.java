// 2026-12-18 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.scope_view_refresh;
import df.idea.support.Assertions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.event.TreeModelEvent;
import javax.swing.event.TreeModelListener;
import javax.swing.tree.TreePath;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-18
// "Synchronize ScopeViewTreeModel single-root invalidation with ProjectFileTreeModel":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/14
public final class ScopeViewRefreshSynchronizerTest {
	private static final Assertions A = new Assertions();
	/**
	 * - @used-by build.ps1
	 */
	public static void main(String[] args) {
		testClearsSingleRootChildrenValidOnGroupStructureChanged();
		testLeavesNonSingleRootGroupAndPlainFileNodesUntouched();
		testHealsWedgedSubtreeWhereChildrenValidOverInvalidFileNode();
		testAttachIsIdempotentAndSkipsNullOrUnsupportedPane();
		System.out.println("UNIT_TESTS_PASSED=" + A.passedCount());
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#main(String[])}
	 */
	private static void testAttachIsIdempotentAndSkipsNullOrUnsupportedPane() {
		FakeAdapter adapter = new FakeAdapter();
		FakeTreeModel model = new FakeTreeModel(new FakeNode("project", null, null));
		FakeScopePane pane = new FakeScopePane(model);
		boolean firstAttach = ScopeViewRefreshSynchronizer.attachOrHeal(pane, adapter);
		boolean secondAttach = ScopeViewRefreshSynchronizer.attachOrHeal(pane, adapter);
		boolean nullPaneAttach = ScopeViewRefreshSynchronizer.attachOrHeal(null, adapter);
		boolean nullModelAttach = ScopeViewRefreshSynchronizer.attachOrHeal(new FakeScopePane(null), adapter);
		boolean foreignModelAttach = ScopeViewRefreshSynchronizer.attachOrHeal("not-a-scope-pane", adapter);
		A.assertTrue("first attach succeeds", firstAttach);
		A.assertTrue("second attach succeeds idempotently", secondAttach);
		A.assertEquals("listener registered exactly once per model", 1, model.listeners.size());
		A.assertTrue("null pane returns false", !nullPaneAttach);
		A.assertTrue("null model returns false", !nullModelAttach);
		A.assertTrue("foreign pane returns false", !foreignModelAttach);
		boolean detached = ScopeViewRefreshSynchronizer.detach(model, adapter);
		A.assertTrue("detach removes registered listener", detached);
		A.assertEquals("listener list empty after detach", 0, model.listeners.size());
		boolean reattached = ScopeViewRefreshSynchronizer.attachOrHeal(pane, adapter);
		A.assertTrue("model can reattach cleanly after detach", reattached);
		A.assertEquals("listener count restored to 1", 1, model.listeners.size());
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#main(String[])}
	 */
	private static void testClearsSingleRootChildrenValidOnGroupStructureChanged() {
		FakeAdapter adapter = new FakeAdapter();
		FakeFileNode rootFile = new FakeFileNode("rootDir", true);
		FakeNode rootNode = new FakeNode("root", null, rootFile);
		FakeNode groupNode = new FakeNode("group", rootNode, null);
		groupNode.children.add(rootNode);
		FakeNode projectNode = new FakeNode("project", null, null);
		projectNode.children.add(groupNode);
		projectNode.roots.put("rootDir", rootNode);
		FakeTreeModel model = new FakeTreeModel(projectNode);
		FakeScopePane pane = new FakeScopePane(model);
		boolean attached = ScopeViewRefreshSynchronizer.attachOrHeal(pane, adapter);
		A.assertTrue("synchronizer attached to healthy model", attached);
		A.assertEquals("healthy attach does not trigger invalidate", 0, model.invalidateCount);
		rootFile.valid = false;
		groupNode.childrenValid = false;
		model.fireStructureChanged(new TreePath(new Object[]{projectNode, groupNode}));
		A.assertTrue("GroupNode structure change clears wrapped RootNode.childrenValid", !rootNode.childrenValid);
		A.assertTrue("GroupNode remains invalidated for AsyncTreeModel reload", !groupNode.childrenValid);
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#main(String[])}
	 */
	private static void testHealsWedgedSubtreeWhereChildrenValidOverInvalidFileNode() {
		FakeAdapter adapter = new FakeAdapter();
		FakeFileNode rootFile = new FakeFileNode("rootDir", false);
		FakeFileNode subDirFile = new FakeFileNode("21-40", false);
		FakeNode subDirNode = new FakeNode("21-40", null, subDirFile);
		FakeNode rootNode = new FakeNode("root", null, rootFile);
		rootNode.children.add(subDirNode);
		FakeNode groupNode = new FakeNode("group", rootNode, null);
		FakeNode projectNode = new FakeNode("project", null, null);
		projectNode.children.add(groupNode);
		projectNode.roots.put("rootDir", rootNode);
		FakeTreeModel model = new FakeTreeModel(projectNode);
		FakeScopePane pane = new FakeScopePane(model);
		boolean attached = ScopeViewRefreshSynchronizer.attachOrHeal(pane, adapter);
		A.assertTrue("attach succeeds on wedged tree", attached);
		A.assertTrue("wedged RootNode.childrenValid cleared", !rootNode.childrenValid);
		A.assertTrue("wedged nested FileNode.childrenValid cleared", !subDirNode.childrenValid);
		A.assertTrue("parent GroupNode.childrenValid cleared", !groupNode.childrenValid);
		A.assertEquals("model invalidated once to reload wedged subtree", 1, model.invalidateCount);
		A.assertTrue("ScopeViewPane updated from root", pane.updatedFromRoot);
	}
	/**
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest#main(String[])}
	 */
	private static void testLeavesNonSingleRootGroupAndPlainFileNodesUntouched() {
		FakeAdapter adapter = new FakeAdapter();
		FakeFileNode f1 = new FakeFileNode("rootA", true);
		FakeFileNode f2 = new FakeFileNode("rootB", true);
		FakeFileNode childFile = new FakeFileNode("sub", true);
		FakeNode r1 = new FakeNode("rootA", null, f1);
		FakeNode r2 = new FakeNode("rootB", null, f2);
		FakeNode plainChild = new FakeNode("sub", null, childFile);
		FakeNode multiGroup = new FakeNode("multiGroup", null, null);
		multiGroup.isGroup = true;
		multiGroup.children.add(r1);
		multiGroup.children.add(r2);
		FakeNode projectNode = new FakeNode("project", null, null);
		projectNode.children.add(multiGroup);
		FakeTreeModel model = new FakeTreeModel(projectNode);
		FakeScopePane pane = new FakeScopePane(model);
		ScopeViewRefreshSynchronizer.attachOrHeal(pane, adapter);
		model.fireStructureChanged(new TreePath(new Object[]{projectNode, multiGroup}));
		model.fireStructureChanged(new TreePath(new Object[]{projectNode, multiGroup, r1, plainChild}));
		A.assertTrue("multi-root child 1 remains valid", r1.childrenValid);
		A.assertTrue("multi-root child 2 remains valid", r2.childrenValid);
		A.assertTrue("plain child remains valid", plainChild.childrenValid);
		A.assertEquals("no spurious invalidate on healthy multi-root event", 0, model.invalidateCount);
	}
	private static final class FakeAdapter implements ScopeViewModelAdapter {
		/**
		 * - @used-by {@link ScopeViewModelAdapter#addTreeModelListener(Object, TreeModelListener)}
		 * @see ScopeViewModelAdapter#addTreeModelListener(Object, TreeModelListener)
		 */
		@Override
		public void addTreeModelListener(@NotNull Object model, @NotNull TreeModelListener listener) {
			((FakeTreeModel) model).listeners.add(listener);
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getBackingFileNode(Object)}
		 * @see ScopeViewModelAdapter#getBackingFileNode(Object)
		 */
		@Override
		public @Nullable Object getBackingFileNode(@NotNull Object treeNode) {
			return ((FakeNode) treeNode).backingFileNode;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getCachedChildren(Object)}
		 * @see ScopeViewModelAdapter#getCachedChildren(Object)
		 */
		@Override
		public @Nullable Collection<?> getCachedChildren(@NotNull Object treeNode) {
			return ((FakeNode) treeNode).children;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getGroupSingleRoot(Object)}
		 * @see ScopeViewModelAdapter#getGroupSingleRoot(Object)
		 */
		@Override
		public @Nullable Object getGroupSingleRoot(@NotNull Object groupNode) {
			return ((FakeNode) groupNode).singleRoot;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getInvoker(Object)}
		 * @see ScopeViewModelAdapter#getInvoker(Object)
		 */
		@Override
		public @Nullable Object getInvoker(@NotNull Object model) {
			return ((FakeTreeModel) model).invoker;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getProjectRootNode(Object)}
		 * @see ScopeViewModelAdapter#getProjectRootNode(Object)
		 */
		@Override
		public @Nullable Object getProjectRootNode(@NotNull Object model) {
			return ((FakeTreeModel) model).root;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getProjectRoots(Object)}
		 * @see ScopeViewModelAdapter#getProjectRoots(Object)
		 */
		@Override
		public @Nullable Collection<?> getProjectRoots(@NotNull Object projectNode) {
			return ((FakeNode) projectNode).roots.values();
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getTreeModel(Object)}
		 * @see ScopeViewModelAdapter#getTreeModel(Object)
		 */
		@Override
		public @Nullable Object getTreeModel(@NotNull Object scopePane) {
			Object r = null;
			if (scopePane instanceof FakeScopePane fp) {
				r = fp.model;
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#invalidateAll(Object)}
		 * @see ScopeViewModelAdapter#invalidateAll(Object)
		 */
		@Override
		public void invalidateAll(@NotNull Object model) {
			((FakeTreeModel) model).invalidate();
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#invokeOnModelThread(Object, Runnable)}
		 * @see ScopeViewModelAdapter#invokeOnModelThread(Object, Runnable)
		 */
		@Override
		public void invokeOnModelThread(@NotNull Object invoker, @NotNull Runnable task) {
			task.run();
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isBackingFileNodeValid(Object)}
		 * @see ScopeViewModelAdapter#isBackingFileNodeValid(Object)
		 */
		@Override
		public boolean isBackingFileNodeValid(@NotNull Object fileNode) {
			return ((FakeFileNode) fileNode).valid;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isChildrenValid(Object)}
		 * @see ScopeViewModelAdapter#isChildrenValid(Object)
		 */
		@Override
		public boolean isChildrenValid(@NotNull Object treeNode) {
			return ((FakeNode) treeNode).childrenValid;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isGroupNode(Object)}
		 * @see ScopeViewModelAdapter#isGroupNode(Object)
		 */
		@Override
		public boolean isGroupNode(@Nullable Object node) {
			boolean r = false;
			if (node instanceof FakeNode fn) {
				r = fn.isGroup || null != fn.singleRoot;
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isScopeTreeModel(Object)}
		 * @see ScopeViewModelAdapter#isScopeTreeModel(Object)
		 */
		@Override
		public boolean isScopeTreeModel(@Nullable Object model) {
			return model instanceof FakeTreeModel;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isTreeNode(Object)}
		 * @see ScopeViewModelAdapter#isTreeNode(Object)
		 */
		@Override
		public boolean isTreeNode(@Nullable Object node) {
			return node instanceof FakeNode;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#removeTreeModelListener(Object, TreeModelListener)}
		 * @see ScopeViewModelAdapter#removeTreeModelListener(Object, TreeModelListener)
		 */
		@Override
		public void removeTreeModelListener(@NotNull Object model, @NotNull TreeModelListener listener) {
			((FakeTreeModel) model).listeners.remove(listener);
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#setChildrenValid(Object, boolean)}
		 * @see ScopeViewModelAdapter#setChildrenValid(Object, boolean)
		 */
		@Override
		public void setChildrenValid(@NotNull Object treeNode, boolean valid) {
			((FakeNode) treeNode).childrenValid = valid;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#updatePaneFromRoot(Object)}
		 * @see ScopeViewModelAdapter#updatePaneFromRoot(Object)
		 */
		@Override
		public void updatePaneFromRoot(@NotNull Object scopePane) {
			if (scopePane instanceof FakeScopePane fp) {
				fp.updatedFromRoot = true;
				if (null != fp.model) {
					fp.model.invalidate();
				}
			}
		}
	}
	private static final class FakeFileNode {
		private final String name;
		private boolean valid;
		/**
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testClearsSingleRootChildrenValidOnGroupStructureChanged()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testHealsWedgedSubtreeWhereChildrenValidOverInvalidFileNode()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testLeavesNonSingleRootGroupAndPlainFileNodesUntouched()}
		 */
		private FakeFileNode(String name, boolean valid) {
			this.name = name;
			this.valid = valid;
		}
		/**
		 * - @used-by {@link Object#toString()}
		 * @see Object#toString()
		 */
		@Override
		public String toString() {
			return name;
		}
	}
	private static final class FakeNode {
		private final @Nullable FakeFileNode backingFileNode;
		private final List<FakeNode> children = new ArrayList<>();
		private boolean childrenValid = true;
		private boolean isGroup;
		private final String name;
		private final Map<Object, FakeNode> roots = new LinkedHashMap<>();
		private final @Nullable FakeNode singleRoot;
		/**
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testAttachIsIdempotentAndSkipsNullOrUnsupportedPane()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testClearsSingleRootChildrenValidOnGroupStructureChanged()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testHealsWedgedSubtreeWhereChildrenValidOverInvalidFileNode()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testLeavesNonSingleRootGroupAndPlainFileNodesUntouched()}
		 */
		private FakeNode(String name, @Nullable FakeNode singleRoot, @Nullable FakeFileNode backingFileNode) {
			this.name = name;
			this.singleRoot = singleRoot;
			this.isGroup = null != singleRoot;
			this.backingFileNode = backingFileNode;
		}
		/**
		 * - @used-by {@link Object#toString()}
		 * @see Object#toString()
		 */
		@Override
		public String toString() {
			return name;
		}
	}
	private static final class FakeScopePane {
		private final @Nullable FakeTreeModel model;
		private boolean updatedFromRoot;
		/**
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testAttachIsIdempotentAndSkipsNullOrUnsupportedPane()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testClearsSingleRootChildrenValidOnGroupStructureChanged()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testHealsWedgedSubtreeWhereChildrenValidOverInvalidFileNode()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testLeavesNonSingleRootGroupAndPlainFileNodesUntouched()}
		 */
		private FakeScopePane(@Nullable FakeTreeModel model) {
			this.model = model;
		}
	}
	private static final class FakeTreeModel {
		private int invalidateCount;
		private final Object invoker = new Object();
		private final List<TreeModelListener> listeners = new CopyOnWriteArrayList<>();
		private final FakeNode root;
		/**
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testAttachIsIdempotentAndSkipsNullOrUnsupportedPane()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testClearsSingleRootChildrenValidOnGroupStructureChanged()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testHealsWedgedSubtreeWhereChildrenValidOverInvalidFileNode()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testLeavesNonSingleRootGroupAndPlainFileNodesUntouched()}
		 */
		private FakeTreeModel(FakeNode root) {
			this.root = root;
		}
		/**
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testClearsSingleRootChildrenValidOnGroupStructureChanged()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest#testLeavesNonSingleRootGroupAndPlainFileNodesUntouched()}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeTreeModel#invalidate()}
		 */
		private void fireStructureChanged(TreePath path) {
			TreeModelEvent event = new TreeModelEvent(this, path);
			for (TreeModelListener l : listeners) {
				l.treeStructureChanged(event);
			}
		}
		/**
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#invalidateAll(Object)}
		 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#updatePaneFromRoot(Object)}
		 */
		private void invalidate() {
			invalidateCount++;
			root.childrenValid = false;
			fireStructureChanged(new TreePath(root));
		}
	}
}
