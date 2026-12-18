// 2026-12-18 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.scope_view_refresh;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.LightVirtualFile;
import df.idea.support.Assertions;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
// 2026-12-18
// "Synchronize ScopeViewTreeModel single-root invalidation with ProjectFileTreeModel":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/14
public final class IdeScopeViewRefreshIntegrationTest {
	private static final Assertions A = new Assertions();
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 */
	private static Object allocateInstance(Class<?> clazz) throws Exception {
		Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
		Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
		theUnsafe.setAccessible(true);
		Object unsafe = theUnsafe.get(null);
		Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
		return allocate.invoke(unsafe, clazz);
	}
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#verifyRealIdeaBindingsResolveAndRoundTrip()}
	 */
	private static VirtualFile fakeVirtualFile(String name) {
		return new LightVirtualFile(name);
	}
	/**
	 * - @used-by build.ps1
	 */
	public static void main(String[] args) throws Exception {
		verifyRealIdeaBindingsResolveAndRoundTrip();
		verifyNoHardInternalReferencesInProductionBytecode();
		System.out.println("INTEGRATION_TESTS_PASSED=" + A.passedCount());
	}
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#main(String[])}
	 */
	private static void verifyNoHardInternalReferencesInProductionBytecode() throws Exception {
		URI codeSource = ScopeViewRefreshActivity.class.getProtectionDomain().getCodeSource().getLocation().toURI();
		Path root = Path.of(codeSource);
		Path pkgDir = root.resolve("df/idea/feature/scope_view_refresh");
		A.assertTrue("compiled package dir exists: " + pkgDir, Files.isDirectory(pkgDir));
		List<Path> classFiles;
		try (Stream<Path> walk = Files.list(pkgDir)) {
			classFiles = walk.filter(p -> p.getFileName().toString().endsWith(".class")).sorted().toList();
		}
		A.assertTrue("at least 3 production class files exist", 3 <= classFiles.size());
		ClassFile cf = ClassFile.of();
		for (Path classFile : classFiles) {
			String name = classFile.getFileName().toString();
			if (!name.contains("Test")) {
				byte[] bytes = Files.readAllBytes(classFile);
				ClassModel model = cf.parse(bytes);
				for (PoolEntry entry : model.constantPool()) {
					if (entry instanceof ClassEntry ce) {
						String internalName = ce.asInternalName();
						A.assertTrue(
							name + " must not hard-reference ScopeView internal class " + internalName,
							!internalName.startsWith("com/intellij/ide/scopeView/")
								&& !internalName.startsWith("com/intellij/ui/tree/project/")
						);
					}
				}
			}
		}
	}
	/**
	 * - @used-by {@link IdeScopeViewRefreshIntegrationTest#main(String[])}
	 */
	private static void verifyRealIdeaBindingsResolveAndRoundTrip() throws Exception {
		ScopeViewModelAdapter adapter = ScopeViewModelAdapter.bind();
		A.assertTrue("ScopeViewModelAdapter.Reflective.tryBind succeeds on IDEA 2026.3 classpath", null != adapter);
		A.assertTrue("null model safely rejected", !adapter.isScopeTreeModel(null));
		A.assertTrue("null node safely rejected", !adapter.isGroupNode(null));
		A.assertTrue("null tree node safely rejected", !adapter.isTreeNode(null));
		A.assertEquals("unrelated pane yields null treeModel", null, adapter.getTreeModel(new Object()));
		Class<?> pfNodeClass = Class.forName("com.intellij.ui.tree.project.ProjectFileTreeModel$FileNode");
		Class<?> pfSuperNodeClass = Class.forName("com.intellij.ui.tree.project.ProjectFileTreeModel$Node");
		Object realBackingFileNode = allocateInstance(pfNodeClass);
		Field fileField = pfNodeClass.getDeclaredField("file");
		fileField.setAccessible(true);
		fileField.set(realBackingFileNode, fakeVirtualFile("rootDir"));
		Field validField = pfSuperNodeClass.getDeclaredField("valid");
		validField.setAccessible(true);
		validField.setBoolean(realBackingFileNode, false);
		A.assertTrue("adapter reads real ProjectFileTreeModel$Node.valid == false", !adapter.isBackingFileNodeValid(realBackingFileNode));
		validField.setBoolean(realBackingFileNode, true);
		A.assertTrue("adapter reads real ProjectFileTreeModel$Node.valid == true", adapter.isBackingFileNodeValid(realBackingFileNode));
		Class<?> svNodeClass = Class.forName("com.intellij.ide.scopeView.ScopeViewTreeModel$Node");
		Class<?> svFileNodeClass = Class.forName("com.intellij.ide.scopeView.ScopeViewTreeModel$FileNode");
		Class<?> svRootNodeClass = Class.forName("com.intellij.ide.scopeView.ScopeViewTreeModel$RootNode");
		Object realRootNode = allocateInstance(svRootNodeClass);
		Field nodeField = svFileNodeClass.getDeclaredField("node");
		nodeField.setAccessible(true);
		nodeField.set(realRootNode, realBackingFileNode);
		Field childrenValidField = svNodeClass.getDeclaredField("childrenValid");
		childrenValidField.setAccessible(true);
		childrenValidField.setBoolean(realRootNode, true);
		A.assertTrue("adapter recognizes real RootNode as treeNode", adapter.isTreeNode(realRootNode));
		A.assertTrue("adapter reads real RootNode.childrenValid == true", adapter.isChildrenValid(realRootNode));
		A.assertEquals("adapter reads real FileNode.node", realBackingFileNode, adapter.getBackingFileNode(realRootNode));
		adapter.setChildrenValid(realRootNode, false);
		A.assertTrue("adapter clears real RootNode.childrenValid to false", !adapter.isChildrenValid(realRootNode));
	}
}
