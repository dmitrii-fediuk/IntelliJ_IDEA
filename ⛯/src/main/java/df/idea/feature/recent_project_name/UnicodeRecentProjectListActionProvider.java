// 2026-12-14 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.recent_project_name;
import com.intellij.ide.RecentProjectListActionProvider;
import com.intellij.ide.RecentProjectsManagerBase;
import com.intellij.ide.ReopenProjectAction;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.extensions.ExtensionPointName;
import com.intellij.openapi.util.io.FileUtilRt;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-14
// "Restore supplementary Unicode characters in Recent Projects names":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/11
public final class UnicodeRecentProjectListActionProvider extends RecentProjectListActionProvider {
	private static final String BRANCHES_PROVIDER_EP = "com.intellij.recentProjectsBranchesProvider";
	private static final Logger LOG = Logger.getInstance(UnicodeRecentProjectListActionProvider.class);
	private final DotIdeaProjectNameReader nameReader;
	/**
	 * - @used-by META-INF/plugin.xml
	 * - @used-by {@link IdeRecentProjectNameIntegrationTest#verifyEndToEndRecoveryFromPlatformJdomUtilDamage()}
	 */
	public UnicodeRecentProjectListActionProvider() {
		this(new DotIdeaProjectNameReader());
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testProviderRestoresStrippedNamesAndDisambiguatesDuplicates()}
	 */
	UnicodeRecentProjectListActionProvider(@NotNull DotIdeaProjectNameReader nameReader) {
		this.nameReader = nameReader;
	}
	/**
	 * - @used-by {@link RecentProjectListActionProvider#createOpenAction(String, Set, RecentProjectsManagerBase)}
	 * @see RecentProjectListActionProvider#createOpenAction(String, Set, RecentProjectsManagerBase)
	 */
	@Override
	@SuppressWarnings({"rawtypes", "unchecked"})
	protected @NotNull ReopenProjectAction createOpenAction(
		@NotNull String path,
		@NotNull Set duplicates,
		@NotNull RecentProjectsManagerBase recentProjectManager
	) {
		return resolveAction(
			path,
			recentProjectManager.getDisplayName(path),
			recentProjectManager.getProjectName(path),
			recentProjectManager::getRecentPaths,
			recentProjectManager::getProjectName,
			UnicodeRecentProjectListActionProvider::lookupCurrentBranch,
			() -> recentProjectManager.getActivationTimestamp(path),
			() -> super.createOpenAction(path, duplicates, recentProjectManager)
		);
	}
	/**
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#resolveAction(String, String, String, Supplier, Function, BiFunction, Supplier, Supplier)}
	 */
	private boolean isResolvedNameDistinct(
		@NotNull String path,
		@NotNull String resolvedName,
		@Nullable String storedProjectName,
		@NotNull Supplier<List<String>> recentPathsSupplier,
		@NotNull Function<String, String> storedNameLookup
	) {
		boolean r = true;
		List<String> recentPaths = recentPathsSupplier.get();
		if (null != recentPaths) {
			for (String otherPath : recentPaths) {
				if (path.equals(otherPath)) {
					continue;
				}
				String otherStored = storedNameLookup.apply(otherPath);
				boolean candidateCollision = resolvedName.equals(otherStored)
					|| (null != storedProjectName && storedProjectName.equals(otherStored));
				if (candidateCollision) {
					String otherFile = nameReader.readProjectName(otherPath);
					String otherEffective = null != otherFile ? otherFile : otherStored;
					if (resolvedName.equals(otherEffective)) {
						r = false;
						break;
					}
				}
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#createOpenAction(String, Set, RecentProjectsManagerBase)}
	 * - @uses com.intellij.ide.vcs.RecentProjectsBranchesProvider
	 */
	private static @Nullable String lookupCurrentBranch(@NotNull String projectPath, boolean nameIsDistinct) {
		String r = null;
		if (null != ApplicationManager.getApplication()) {
			try {
				ExtensionPointName<Object> ep = ExtensionPointName.create(BRANCHES_PROVIDER_EP);
				for (Object provider : ep.getExtensionList()) {
					Method method = provider.getClass().getMethod("getCurrentBranch", String.class, boolean.class);
					Object branch = method.invoke(provider, projectPath, nameIsDistinct);
					if (branch instanceof String text && !text.isEmpty()) {
						r = text;
						break;
					}
				}
			}
			catch (LinkageError | ReflectiveOperationException | RuntimeException e) {
				LOG.debug("Unable to resolve branch name for recent project", e);
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link IdeRecentProjectNameIntegrationTest#verifyEndToEndRecoveryFromPlatformJdomUtilDamage()}
	 * - @used-by {@link RecentProjectNameCoreTest#testProviderRestoresStrippedNamesAndDisambiguatesDuplicates()}
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#createOpenAction(String, Set, RecentProjectsManagerBase)}
	 */
	@NotNull ReopenProjectAction resolveAction(
		@NotNull String path,
		@Nullable String explicitDisplayName,
		@Nullable String storedProjectName,
		@NotNull Supplier<List<String>> recentPathsSupplier,
		@NotNull Function<String, String> storedNameLookup,
		@NotNull BiFunction<String, Boolean, String> branchLookup,
		@NotNull Supplier<Long> activationTimestampSupplier,
		@NotNull Supplier<ReopenProjectAction> baseActionSupplier
	) {
		ReopenProjectAction r = null;
		if (null == explicitDisplayName || explicitDisplayName.isBlank()) {
			String fileName = nameReader.readProjectName(path);
			if (null != fileName && !fileName.equals(storedProjectName) && DotIdeaProjectNameReader.containsNonBmp(fileName)) {
				boolean distinct = isResolvedNameDistinct(path, fileName, storedProjectName, recentPathsSupplier, storedNameLookup);
				String menuDisplayName = distinct ? fileName : FileUtilRt.toSystemDependentName(path);
				String branch = branchLookup.apply(path, distinct);
				r = new UnicodeReopenProjectAction(
					path,
					fileName,
					menuDisplayName,
					fileName,
					branch,
					activationTimestampSupplier.get()
				);
			}
		}
		if (null == r) {
			r = baseActionSupplier.get();
		}
		return r;
	}
}
