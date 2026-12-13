// 2026-12-13 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.window_title;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.impl.FrameTitleBuilder;
import com.intellij.openapi.wm.impl.PlatformFrameTitleBuilder;
import java.util.function.Function;
import kotlin.coroutines.Continuation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-13
// "Add custom window title service and frame title-lock enforcement":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/9
public final class CustomFrameTitleBuilder extends FrameTitleBuilder {
	private static final Logger LOG = Logger.getInstance(CustomFrameTitleBuilder.class);
	private final FrameTitleBuilder delegate;
	private final Function<Project, String> titleSupplier;
	/**
	 * - @used-by META-INF/plugin.xml
	 */
	public CustomFrameTitleBuilder() {
		this(new PlatformFrameTitleBuilder(), CustomFrameTitleBuilder::lookupCustomTitle);
	}
	/**
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 */
	CustomFrameTitleBuilder(
		@NotNull FrameTitleBuilder delegate,
		@NotNull Function<Project, String> titleSupplier
	) {
		this.delegate = delegate;
		this.titleSupplier = titleSupplier;
	}
	/**
	 * - @used-by {@link FrameTitleBuilder#getFileTitle(Project, VirtualFile)}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 * @see FrameTitleBuilder#getFileTitle(Project, VirtualFile)
	 */
	@Override
	public @NotNull String getFileTitle(@NotNull Project project, @NotNull VirtualFile file) {
		String r;
		if (null != titleSupplier.apply(project)) {
			r = "";
		}
		else {
			r = delegate.getFileTitle(project, file);
		}
		return r;
	}
	/**
	 * - @used-by {@link FrameTitleBuilder#getFileTitleAsync(Project, VirtualFile, Continuation)}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 * @see FrameTitleBuilder#getFileTitleAsync(Project, VirtualFile, Continuation)
	 */
	@Override
	public @Nullable Object getFileTitleAsync(
		@NotNull Project project,
		@NotNull VirtualFile file,
		@NotNull Continuation<? super String> continuation
	) {
		Object r;
		if (null != titleSupplier.apply(project)) {
			r = "";
		}
		else {
			r = delegate.getFileTitleAsync(project, file, continuation);
		}
		return r;
	}
	/**
	 * - @used-by {@link FrameTitleBuilder#getProjectTitle(Project)}
	 * - @used-by {@link WindowTitleCoreTest#testFrameTitleBuilderDecorator()}
	 * @see FrameTitleBuilder#getProjectTitle(Project)
	 */
	@Override
	public @NotNull String getProjectTitle(@NotNull Project project) {
		String custom = titleSupplier.apply(project);
		String r;
		if (null != custom) {
			r = custom;
		}
		else {
			r = delegate.getProjectTitle(project);
		}
		return r;
	}
	/**
	 * - @used-by {@link CustomFrameTitleBuilder#CustomFrameTitleBuilder()}
	 */
	private static @Nullable String lookupCustomTitle(@NotNull Project project) {
		String r = null;
		try {
			CustomTitleProjectService service = CustomTitleProjectService.getInstance(project);
			if (null != service) {
				r = service.getCustomTitle();
			}
		}
		catch (LinkageError | RuntimeException e) {
			LOG.debug("Unable to read CustomTitleProjectService for frame title", e);
		}
		return r;
	}
}
