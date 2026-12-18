// 2026-12-18 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.scope_view_refresh;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import javax.swing.event.TreeModelListener;
import javax.swing.tree.TreeModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-18
// "Synchronize ScopeViewTreeModel single-root invalidation with ProjectFileTreeModel":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/14
interface ScopeViewModelAdapter {
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#addTreeModelListener(Object, TreeModelListener)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#getOrCreateSynchronizer(Object, Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#addTreeModelListener(Object, TreeModelListener)}
	 */
	void addTreeModelListener(@NotNull Object model, @NotNull TreeModelListener listener);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#getBackingFileNode(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearChildrenValidIfBackingInvalid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#getBackingFileNode(Object)}
	 */
	@Nullable Object getBackingFileNode(@NotNull Object treeNode);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#getCachedChildren(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#collectNodes(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#getCachedChildren(Object)}
	 */
	@Nullable Collection<?> getCachedChildren(@NotNull Object treeNode);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#getGroupSingleRoot(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearGroupSingleRootValid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#collectNodes(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#treeStructureChanged(TreeModelEvent)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#getGroupSingleRoot(Object)}
	 */
	@Nullable Object getGroupSingleRoot(@NotNull Object groupNode);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#getInvoker(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#attachOrHeal(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#getInvoker(Object)}
	 */
	@Nullable Object getInvoker(@NotNull Object model);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#getProjectRootNode(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#collectReachableNodes(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#getProjectRootNode(Object)}
	 */
	@Nullable Object getProjectRootNode(@NotNull Object model);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#getProjectRoots(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#collectNodes(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#getProjectRoots(Object)}
	 */
	@Nullable Collection<?> getProjectRoots(@NotNull Object projectNode);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#getTreeModel(Object)}
	 * - @used-by {@link ScopeViewRefreshService#trackPane(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#attachOrHeal(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#getTreeModel(Object)}
	 */
	@Nullable Object getTreeModel(@NotNull Object scopePane);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#invalidateAll(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#invalidateAll(Object)}
	 */
	void invalidateAll(@NotNull Object model);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#invokeOnModelThread(Object, Runnable)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#attachOrHeal(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#invokeOnModelThread(Object, Runnable)}
	 */
	void invokeOnModelThread(@NotNull Object invoker, @NotNull Runnable task);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#isBackingFileNodeValid(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearChildrenValidIfBackingInvalid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#isBackingFileNodeValid(Object)}
	 */
	boolean isBackingFileNodeValid(@NotNull Object fileNode);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#isChildrenValid(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearChildrenValidIfBackingInvalid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearGroupSingleRootValid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#isChildrenValid(Object)}
	 */
	boolean isChildrenValid(@NotNull Object treeNode);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#isGroupNode(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearGroupSingleRootValid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#collectNodes(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#treeStructureChanged(TreeModelEvent)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#isGroupNode(Object)}
	 */
	boolean isGroupNode(@Nullable Object node);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#isScopeTreeModel(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#attachOrHeal(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#detach(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#isScopeTreeModel(Object)}
	 */
	boolean isScopeTreeModel(@Nullable Object model);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#isTreeNode(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearChildrenValidIfBackingInvalid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#isTreeNode(Object)}
	 */
	boolean isTreeNode(@Nullable Object node);
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#removeTreeModelListener(Object, TreeModelListener)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#detach(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#removeTreeModelListener(Object, TreeModelListener)}
	 */
	void removeTreeModelListener(@NotNull Object model, @NotNull TreeModelListener listener);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#setChildrenValid(Object, boolean)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearChildrenValidIfBackingInvalid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#clearGroupSingleRootValid(Object, ScopeViewModelAdapter)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#setChildrenValid(Object, boolean)}
	 */
	void setChildrenValid(@NotNull Object treeNode, boolean valid);
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 * - @used-by {@link ScopeViewRefreshActivity#execute(Project, Continuation)}
	 * - @used-by {@link ScopeViewRefreshService#dispose()}
	 */
	static @Nullable ScopeViewModelAdapter bind() {
		return ReflectiveBinding.create();
	}
	/**
	 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#updatePaneFromRoot(Object)}
	 * - @used-by {@link ScopeViewRefreshSynchronizer#healModel()}
	 * - @used-by {@link ScopeViewRefreshSynchronizerTest.FakeAdapter#updatePaneFromRoot(Object)}
	 */
	void updatePaneFromRoot(@NotNull Object scopePane);
	final class ReflectiveBinding implements ScopeViewModelAdapter {
		private static final String CLASS_INVOKER = "com.intellij.util.concurrency.Invoker";
		private static final String CLASS_PF_NODE = "com.intellij.ui.tree.project.ProjectFileTreeModel$Node";
		private static final String CLASS_SCOPE_FILE_NODE = "com.intellij.ide.scopeView.ScopeViewTreeModel$FileNode";
		private static final String CLASS_SCOPE_GROUP_NODE = "com.intellij.ide.scopeView.ScopeViewTreeModel$GroupNode";
		private static final String CLASS_SCOPE_NODE = "com.intellij.ide.scopeView.ScopeViewTreeModel$Node";
		private static final String CLASS_SCOPE_PANE = "com.intellij.ide.scopeView.ScopeViewPane";
		private static final String CLASS_SCOPE_PROJECT_NODE = "com.intellij.ide.scopeView.ScopeViewTreeModel$ProjectNode";
		private static final String CLASS_SCOPE_TREE_MODEL = "com.intellij.ide.scopeView.ScopeViewTreeModel";
		private static final Runnable NO_OP = () -> {
		};
		private final Field backingFileNodeField;
		private final Field backingFileValidField;
		private final Field childrenField;
		private final Field childrenValidField;
		private final Class<?> fileNodeClass;
		private final Method getInvokerMethod;
		private final Method getSingleRootMethod;
		private final Class<?> groupNodeClass;
		private final Method invalidateMethod;
		private final Class<?> invokerClass;
		private final Method invokerInvokeMethod;
		private final Class<?> nodeClass;
		private final Class<?> pfNodeClass;
		private final Field projectRootField;
		private final Class<?> projectNodeClass;
		private final Field projectRootsField;
		private final Class<?> scopePaneClass;
		private final Class<?> scopeTreeModelClass;
		private final Field treeModelRefField;
		private final Method updateFromRootMethod;
		/**
		 * - @used-by {@link ScopeViewModelAdapter.ReflectiveBinding#create()}
		 */
		private ReflectiveBinding(
			Class<?> scopePaneClass,
			Field treeModelRefField,
			Method updateFromRootMethod,
			Class<?> scopeTreeModelClass,
			Field projectRootField,
			Method getInvokerMethod,
			Method invalidateMethod,
			Class<?> invokerClass,
			Method invokerInvokeMethod,
			Class<?> nodeClass,
			Field childrenValidField,
			Field childrenField,
			Class<?> projectNodeClass,
			Field projectRootsField,
			Class<?> groupNodeClass,
			Method getSingleRootMethod,
			Class<?> fileNodeClass,
			Field backingFileNodeField,
			Class<?> pfNodeClass,
			Field backingFileValidField
		) {
			this.scopePaneClass = scopePaneClass;
			this.treeModelRefField = treeModelRefField;
			this.updateFromRootMethod = updateFromRootMethod;
			this.scopeTreeModelClass = scopeTreeModelClass;
			this.projectRootField = projectRootField;
			this.getInvokerMethod = getInvokerMethod;
			this.invalidateMethod = invalidateMethod;
			this.invokerClass = invokerClass;
			this.invokerInvokeMethod = invokerInvokeMethod;
			this.nodeClass = nodeClass;
			this.childrenValidField = childrenValidField;
			this.childrenField = childrenField;
			this.projectNodeClass = projectNodeClass;
			this.projectRootsField = projectRootsField;
			this.groupNodeClass = groupNodeClass;
			this.getSingleRootMethod = getSingleRootMethod;
			this.fileNodeClass = fileNodeClass;
			this.backingFileNodeField = backingFileNodeField;
			this.pfNodeClass = pfNodeClass;
			this.backingFileValidField = backingFileValidField;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#addTreeModelListener(Object, TreeModelListener)}
		 * @see ScopeViewModelAdapter#addTreeModelListener(Object, TreeModelListener)
		 */
		@Override
		public void addTreeModelListener(@NotNull Object model, @NotNull TreeModelListener listener) {
			if (model instanceof TreeModel treeModel) {
				treeModel.addTreeModelListener(listener);
			}
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getBackingFileNode(Object)}
		 * @see ScopeViewModelAdapter#getBackingFileNode(Object)
		 */
		@Override
		public @Nullable Object getBackingFileNode(@NotNull Object treeNode) {
			Object r = null;
			if (fileNodeClass.isInstance(treeNode)) {
				try {
					r = backingFileNodeField.get(treeNode);
				}
				catch (ReflectiveOperationException ignored) {
					r = null;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getCachedChildren(Object)}
		 * @see ScopeViewModelAdapter#getCachedChildren(Object)
		 */
		@Override
		public @Nullable Collection<?> getCachedChildren(@NotNull Object treeNode) {
			Collection<?> r = null;
			if (nodeClass.isInstance(treeNode)) {
				try {
					Object raw = childrenField.get(treeNode);
					if (raw instanceof Collection<?> col) {
						r = col;
					}
				}
				catch (ReflectiveOperationException ignored) {
					r = null;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getGroupSingleRoot(Object)}
		 * @see ScopeViewModelAdapter#getGroupSingleRoot(Object)
		 */
		@Override
		public @Nullable Object getGroupSingleRoot(@NotNull Object groupNode) {
			Object r = null;
			if (groupNodeClass.isInstance(groupNode)) {
				try {
					r = getSingleRootMethod.invoke(groupNode);
				}
				catch (ReflectiveOperationException ignored) {
					r = null;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getInvoker(Object)}
		 * @see ScopeViewModelAdapter#getInvoker(Object)
		 */
		@Override
		public @Nullable Object getInvoker(@NotNull Object model) {
			Object r = null;
			if (scopeTreeModelClass.isInstance(model)) {
				try {
					r = getInvokerMethod.invoke(model);
				}
				catch (ReflectiveOperationException ignored) {
					r = null;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getProjectRootNode(Object)}
		 * @see ScopeViewModelAdapter#getProjectRootNode(Object)
		 */
		@Override
		public @Nullable Object getProjectRootNode(@NotNull Object model) {
			Object r = null;
			if (scopeTreeModelClass.isInstance(model)) {
				try {
					r = projectRootField.get(model);
				}
				catch (ReflectiveOperationException ignored) {
					r = null;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getProjectRoots(Object)}
		 * @see ScopeViewModelAdapter#getProjectRoots(Object)
		 */
		@Override
		public @Nullable Collection<?> getProjectRoots(@NotNull Object projectNode) {
			Collection<?> r = null;
			if (projectNodeClass.isInstance(projectNode)) {
				try {
					Object raw = projectRootsField.get(projectNode);
					if (raw instanceof Map<?, ?> map) {
						r = map.values();
					}
				}
				catch (ReflectiveOperationException ignored) {
					r = null;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#getTreeModel(Object)}
		 * @see ScopeViewModelAdapter#getTreeModel(Object)
		 */
		@Override
		public @Nullable Object getTreeModel(@NotNull Object scopePane) {
			Object r = null;
			if (scopePaneClass.isInstance(scopePane)) {
				try {
					Object ref = treeModelRefField.get(scopePane);
					if (ref instanceof AtomicReference<?> atomicRef) {
						r = atomicRef.get();
					}
				}
				catch (ReflectiveOperationException ignored) {
					r = null;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#invalidateAll(Object)}
		 * @see ScopeViewModelAdapter#invalidateAll(Object)
		 */
		@Override
		public void invalidateAll(@NotNull Object model) {
			if (scopeTreeModelClass.isInstance(model)) {
				try {
					invalidateMethod.invoke(model, NO_OP);
				}
				catch (ReflectiveOperationException ignored) {
				}
			}
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#invokeOnModelThread(Object, Runnable)}
		 * @see ScopeViewModelAdapter#invokeOnModelThread(Object, Runnable)
		 */
		@Override
		public void invokeOnModelThread(@NotNull Object invoker, @NotNull Runnable task) {
			if (invokerClass.isInstance(invoker)) {
				try {
					invokerInvokeMethod.invoke(invoker, task);
				}
				catch (ReflectiveOperationException ignored) {
				}
			}
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isBackingFileNodeValid(Object)}
		 * @see ScopeViewModelAdapter#isBackingFileNodeValid(Object)
		 */
		@Override
		public boolean isBackingFileNodeValid(@NotNull Object fileNode) {
			boolean r = true;
			if (null != fileNode && pfNodeClass.isInstance(fileNode)) {
				try {
					r = backingFileValidField.getBoolean(fileNode);
				}
				catch (ReflectiveOperationException ignored) {
					r = true;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isChildrenValid(Object)}
		 * @see ScopeViewModelAdapter#isChildrenValid(Object)
		 */
		@Override
		public boolean isChildrenValid(@NotNull Object treeNode) {
			boolean r = false;
			if (nodeClass.isInstance(treeNode)) {
				try {
					r = childrenValidField.getBoolean(treeNode);
				}
				catch (ReflectiveOperationException ignored) {
					r = false;
				}
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isGroupNode(Object)}
		 * @see ScopeViewModelAdapter#isGroupNode(Object)
		 */
		@Override
		public boolean isGroupNode(@Nullable Object node) {
			return null != node && groupNodeClass.isInstance(node);
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isScopeTreeModel(Object)}
		 * @see ScopeViewModelAdapter#isScopeTreeModel(Object)
		 */
		@Override
		public boolean isScopeTreeModel(@Nullable Object model) {
			return null != model && scopeTreeModelClass.isInstance(model);
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#isTreeNode(Object)}
		 * @see ScopeViewModelAdapter#isTreeNode(Object)
		 */
		@Override
		public boolean isTreeNode(@Nullable Object node) {
			return null != node && nodeClass.isInstance(node);
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#removeTreeModelListener(Object, TreeModelListener)}
		 * @see ScopeViewModelAdapter#removeTreeModelListener(Object, TreeModelListener)
		 */
		@Override
		public void removeTreeModelListener(@NotNull Object model, @NotNull TreeModelListener listener) {
			if (model instanceof TreeModel treeModel) {
				treeModel.removeTreeModelListener(listener);
			}
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#setChildrenValid(Object, boolean)}
		 * @see ScopeViewModelAdapter#setChildrenValid(Object, boolean)
		 */
		@Override
		public void setChildrenValid(@NotNull Object treeNode, boolean valid) {
			if (nodeClass.isInstance(treeNode)) {
				try {
					childrenValidField.setBoolean(treeNode, valid);
				}
				catch (ReflectiveOperationException ignored) {
				}
			}
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#bind()}
		 * - @used-by {@link df.idea.feature.nested_project_root.IdeProjectRootIntegrationTest#verifyModulelessProjectUntouched(ProjectRootEntityAdapter)}
		 * - @used-by {@link df.idea.feature.nested_project_root.IdeProjectRootIntegrationTest#verifyMultiProjectStorageCleanup(ProjectRootEntityAdapter)}
		 * - @used-by {@link df.idea.feature.nested_project_root.IdeProjectRootIntegrationTest#verifyReactiveEventLogCycle(ProjectRootEntityAdapter)}
		 * - @used-by {@link df.idea.feature.nested_project_root.NestedProjectRootCleanerTest#testDisposedAndNullGuards()}
		 * - @used-by {@link df.idea.feature.nested_project_root.NestedProjectRootCleanerTest#testEventRelevance()}
		 * - @used-by {@link df.idea.feature.nested_project_root.NestedProjectRootCleanerTest#testPlainFlowFallback()}
		 * - @used-by {@link df.idea.feature.nested_project_root.NestedProjectRootCleanerTest#testResilienceAndCancellation()}
		 */
		static @Nullable ScopeViewModelAdapter create() {
			ScopeViewModelAdapter r = null;
			try {
				Class<?> paneCls = Class.forName(CLASS_SCOPE_PANE);
				Field treeRef = paneCls.getDeclaredField("myTreeModel");
				treeRef.setAccessible(true);
				Method updateFromRoot = paneCls.getMethod("updateFromRoot", boolean.class);
				Class<?> modelCls = Class.forName(CLASS_SCOPE_TREE_MODEL);
				Field rootField = modelCls.getDeclaredField("root");
				rootField.setAccessible(true);
				Method getInvoker = modelCls.getMethod("getInvoker");
				Method invalidate = modelCls.getDeclaredMethod("invalidate", Runnable.class);
				invalidate.setAccessible(true);
				Class<?> invokerCls = Class.forName(CLASS_INVOKER);
				Method invoke = invokerCls.getMethod("invoke", Runnable.class);
				Class<?> nodeCls = Class.forName(CLASS_SCOPE_NODE);
				Field childrenValid = nodeCls.getDeclaredField("childrenValid");
				childrenValid.setAccessible(true);
				Field children = nodeCls.getDeclaredField("children");
				children.setAccessible(true);
				Class<?> projectNodeCls = Class.forName(CLASS_SCOPE_PROJECT_NODE);
				Field roots = projectNodeCls.getDeclaredField("roots");
				roots.setAccessible(true);
				Class<?> groupNodeCls = Class.forName(CLASS_SCOPE_GROUP_NODE);
				Method getSingleRoot = groupNodeCls.getDeclaredMethod("getSingleRoot");
				getSingleRoot.setAccessible(true);
				Class<?> fileNodeCls = Class.forName(CLASS_SCOPE_FILE_NODE);
				Field backingNode = fileNodeCls.getDeclaredField("node");
				backingNode.setAccessible(true);
				Class<?> pfNodeCls = Class.forName(CLASS_PF_NODE);
				Field backingValid = pfNodeCls.getDeclaredField("valid");
				backingValid.setAccessible(true);
				r = new ReflectiveBinding(
					paneCls,
					treeRef,
					updateFromRoot,
					modelCls,
					rootField,
					getInvoker,
					invalidate,
					invokerCls,
					invoke,
					nodeCls,
					childrenValid,
					children,
					projectNodeCls,
					roots,
					groupNodeCls,
					getSingleRoot,
					fileNodeCls,
					backingNode,
					pfNodeCls,
					backingValid
				);
			}
			catch (LinkageError | ReflectiveOperationException ignored) {
				r = null;
			}
			return r;
		}
		/**
		 * - @used-by {@link ScopeViewModelAdapter#updatePaneFromRoot(Object)}
		 * @see ScopeViewModelAdapter#updatePaneFromRoot(Object)
		 */
		@Override
		public void updatePaneFromRoot(@NotNull Object scopePane) {
			if (scopePaneClass.isInstance(scopePane)) {
				Runnable task = () -> {
					try {
						updateFromRootMethod.invoke(scopePane, true);
					}
					catch (ReflectiveOperationException ignored) {
					}
				};
				Application app = ApplicationManager.getApplication();
				if (null != app && !app.isDispatchThread()) {
					app.invokeLater(task);
				}
				else if (null == app && !SwingUtilities.isEventDispatchThread()) {
					SwingUtilities.invokeLater(task);
				}
				else {
					task.run();
				}
			}
		}
	}
}
