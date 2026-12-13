// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.impl.FrameTitleBuilder;
import com.intellij.testFramework.LightVirtualFile;
import df.idea.support.Assertions;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add custom window title service and frame title-lock enforcement":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/9
public final class WindowTitleCoreTest {
	private static final Assertions A = new Assertions();
	/**
	 * - @used-by build.ps1
	 */
	public static void main(String[] args) {
		testServiceNormalizationAndReset();
		testFrameTitleBuilderDecorator();
		testFrameTitleControllerEnforcesAndRestores();
		testAttachForProjectHandlesDisposedAndFallback();
		System.out.println("WINDOW_TITLE_CORE_TESTS_PASSED=" + A.passedCount() + " assertions");
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#main(String[])}
	 */
	private static void testAttachForProjectHandlesDisposedAndFallback() {
		Project project = fakeProject("DemoProj");
		CustomTitleProjectService service = new CustomTitleProjectService();
		JFrame frame = new JFrame("DemoProj - init");
		Disposable root = Disposer.newDisposable("attach-for-project-test");
		try {
			WindowTitleFrameController.attachForProject(project, frame, service, root);
			service.setCustomTitle("Custom Label");
			A.assertEquals("attachForProject applies custom title", "Custom Label", frame.getTitle());
			service.setCustomTitle(null);
			A.assertEquals("attachForProject falls back to last default title when no IDE application", "DemoProj - init", frame.getTitle());
		}
		finally {
			Disposer.dispose(root);
			Disposer.dispose(service);
			frame.dispose();
		}
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 */
	private static @NotNull Continuation<String> dummyContinuation() {
		return new Continuation<>() {
			/**
			 * - @used-by {@link WindowTitleCoreTest#dummyContinuation()}
			 * @see Continuation#getContext()
			 */
			@Override
			public @NotNull CoroutineContext getContext() {
				return EmptyCoroutineContext.INSTANCE;
			}
			/**
			 * - @used-by {@link WindowTitleCoreTest#dummyContinuation()}
			 * @see Continuation#resumeWith(Object)
			 */
			@Override
			public void resumeWith(@NotNull Object result) {}
		};
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testAttachForProjectHandlesDisposedAndFallback()}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 */
	private static @NotNull Project fakeProject(@NotNull String name) {
		return (Project) Proxy.newProxyInstance(
			Project.class.getClassLoader(),
			new Class<?>[]{Project.class},
			(proxy, method, args) -> {
				Object r = null;
				String m = method.getName();
				if ("getName".equals(m)) {
					r = name;
				}
				else if ("isDisposed".equals(m)) {
					r = false;
				}
				else if ("equals".equals(m)) {
					r = null != args && 0 < args.length && proxy == args[0];
				}
				else if ("hashCode".equals(m)) {
					r = System.identityHashCode(proxy);
				}
				else if ("toString".equals(m)) {
					r = "FakeProject(" + name + ")";
				}
				else if (boolean.class.equals(method.getReturnType())) {
					r = false;
				}
				return r;
			}
		);
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 */
	private static @NotNull VirtualFile fakeVirtualFile(@NotNull String name) {
		return new LightVirtualFile(name);
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#main(String[])}
	 */
	private static void testFrameTitleBuilderDecorator() {
		Project projectA = fakeProject("ProjectA");
		Project projectB = fakeProject("ProjectB");
		VirtualFile file = fakeVirtualFile("Editor.java");
		CustomTitleProjectService serviceA = new CustomTitleProjectService();
		CustomTitleProjectService serviceB = new CustomTitleProjectService();
		FrameTitleBuilder delegate = new FrameTitleBuilder() {
			/**
			 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
			 * @see FrameTitleBuilder#getFileTitle(Project, VirtualFile)
			 */
			@Override
			public @NotNull String getFileTitle(@NotNull Project project, @NotNull VirtualFile vFile) {
				return "delegate-file:" + vFile.getName();
			}
			/**
			 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
			 * @see FrameTitleBuilder#getFileTitleAsync(Project, VirtualFile, Continuation)
			 */
			@Override
			public @Nullable Object getFileTitleAsync(
				@NotNull Project project,
				@NotNull VirtualFile vFile,
				@NotNull Continuation<? super String> continuation
			) {
				return "delegate-async:" + vFile.getName();
			}
			/**
			 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
			 * @see FrameTitleBuilder#getProjectTitle(Project)
			 */
			@Override
			public @NotNull String getProjectTitle(@NotNull Project project) {
				return "delegate-proj:" + project.getName();
			}
		};
		CustomFrameTitleBuilder builder = new CustomFrameTitleBuilder(
			delegate,
			project -> project == projectA ? serviceA.getCustomTitle() : serviceB.getCustomTitle()
		);
		Continuation<String> cont = dummyContinuation();
		A.assertEquals("unset getProjectTitle delegates", "delegate-proj:ProjectA", builder.getProjectTitle(projectA));
		A.assertEquals("unset getFileTitle delegates", "delegate-file:Editor.java", builder.getFileTitle(projectA, file));
		A.assertEquals(
			"unset getFileTitleAsync delegates",
			"delegate-async:Editor.java",
			builder.getFileTitleAsync(projectA, file, cont)
		);
		serviceA.setCustomTitle("Sprint 42");
		A.assertEquals("active getProjectTitle returns custom title", "Sprint 42", builder.getProjectTitle(projectA));
		A.assertEquals("active getFileTitle returns empty string", "", builder.getFileTitle(projectA, file));
		A.assertEquals(
			"active getFileTitleAsync returns empty string",
			"",
			builder.getFileTitleAsync(projectA, file, cont)
		);
		A.assertEquals("unrelated projectB still delegates project title", "delegate-proj:ProjectB", builder.getProjectTitle(projectB));
		A.assertEquals("unrelated projectB still delegates file title", "delegate-file:Editor.java", builder.getFileTitle(projectB, file));
		serviceA.setCustomTitle("   ");
		A.assertEquals("reset getProjectTitle delegates again", "delegate-proj:ProjectA", builder.getProjectTitle(projectA));
		A.assertEquals("reset getFileTitle delegates again", "delegate-file:Editor.java", builder.getFileTitle(projectA, file));
		A.assertEquals(
			"reset getFileTitleAsync delegates again",
			"delegate-async:Editor.java",
			builder.getFileTitleAsync(projectA, file, cont)
		);
		Disposer.dispose(serviceA);
		Disposer.dispose(serviceB);
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#main(String[])}
	 */
	private static void testFrameTitleControllerEnforcesAndRestores() {
		CustomTitleProjectService service = new CustomTitleProjectService();
		JFrame frame = new JFrame("proj - FileA.java - Administrator");
		AtomicReference<String> headerLabelText = new AtomicReference<>(frame.getTitle());
		frame.addPropertyChangeListener("title", event -> headerLabelText.set(frame.getTitle()));
		AtomicInteger restoreCalls = new AtomicInteger();
		Disposable root = Disposer.newDisposable("window-title-controller-test");
		try {
			WindowTitleFrameController.attach(frame, service, () -> {
				restoreCalls.incrementAndGet();
				frame.setTitle("proj - Restored.java - Administrator");
			}, root);
			frame.setTitle("proj - FileB.java - Administrator");
			A.assertEquals("unset frame updates normally", "proj - FileB.java - Administrator", frame.getTitle());
			service.setCustomTitle("Client X");
			A.assertEquals("setting custom title updates frame immediately", "Client X", frame.getTitle());
			A.assertEquals("header label sees custom title", "Client X", headerLabelText.get());
			frame.setTitle("Client X - Tab1.md - Administrator");
			A.assertEquals("tab switch 1 stays locked to custom title", "Client X", frame.getTitle());
			A.assertEquals("header label stays locked after tab switch 1", "Client X", headerLabelText.get());
			frame.setTitle("proj - Tab2.java - Administrator");
			A.assertEquals("tab switch 2 stays locked to custom title", "Client X", frame.getTitle());
			A.assertEquals("header label stays locked after tab switch 2", "Client X", headerLabelText.get());
			frame.setTitle("Client X - Administrator");
			A.assertEquals("superuser suffix stays suppressed", "Client X", frame.getTitle());
			service.setCustomTitle("");
			A.assertEquals("clearing custom title invokes restorer once", 1, restoreCalls.get());
			A.assertEquals("clearing custom title restores default frame title", "proj - Restored.java - Administrator", frame.getTitle());
			A.assertEquals("header label reflects restored default title", "proj - Restored.java - Administrator", headerLabelText.get());
			Disposer.dispose(root);
			service.setCustomTitle("After Dispose");
			frame.setTitle("Uncontrolled Title");
			A.assertEquals("after dispose frame title is no longer locked", "Uncontrolled Title", frame.getTitle());
		}
		finally {
			Disposer.dispose(root);
			Disposer.dispose(service);
			frame.dispose();
		}
		CustomTitleProjectService fallbackService = new CustomTitleProjectService();
		JFrame fallbackFrame = new JFrame("initial-title");
		Disposable fallbackRoot = Disposer.newDisposable("window-title-fallback-test");
		try {
			WindowTitleFrameController.attach(fallbackFrame, fallbackService, null, fallbackRoot);
			fallbackFrame.setTitle("updated-default");
			fallbackService.setCustomTitle("Temporary");
			A.assertEquals("fallback frame applies custom title", "Temporary", fallbackFrame.getTitle());
			fallbackService.setCustomTitle(null);
			A.assertEquals("null restorer falls back to last default title", "updated-default", fallbackFrame.getTitle());
		}
		finally {
			Disposer.dispose(fallbackRoot);
			Disposer.dispose(fallbackService);
			fallbackFrame.dispose();
		}
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#main(String[])}
	 */
	private static void testServiceNormalizationAndReset() {
		CustomTitleProjectService service = new CustomTitleProjectService();
		Disposable listenerDisposable = Disposer.newDisposable("listener");
		AtomicInteger notifications = new AtomicInteger();
		try {
			A.assertEquals("initial custom title is null", null, service.getCustomTitle());
			A.assertTrue("initial hasCustomTitle is false", !service.hasCustomTitle());
			service.addTitleChangeListener(notifications::incrementAndGet, listenerDisposable);
			service.setCustomTitle("  Alpha  ");
			A.assertEquals("trimmed custom title stored", "Alpha", service.getCustomTitle());
			A.assertTrue("hasCustomTitle is true after set", service.hasCustomTitle());
			A.assertEquals("listener notified once on first set", 1, notifications.get());
			service.setCustomTitle("Alpha");
			A.assertEquals("idempotent set does not re-notify", 1, notifications.get());
			service.setCustomTitle("Line1\r\nLine2");
			A.assertEquals("control newlines normalized to space", "Line1 Line2", service.getCustomTitle());
			A.assertEquals("listener notified on changed value", 2, notifications.get());
			service.setCustomTitle("   \t  ");
			A.assertEquals("blank input resets title to null", null, service.getCustomTitle());
			A.assertTrue("hasCustomTitle is false after blank reset", !service.hasCustomTitle());
			A.assertEquals("listener notified on reset", 3, notifications.get());
			Disposer.dispose(listenerDisposable);
			service.setCustomTitle("Beta");
			A.assertEquals("disposed listener does not receive further events", 3, notifications.get());
		}
		finally {
			Disposer.dispose(listenerDisposable);
			Disposer.dispose(service);
		}
	}
}
