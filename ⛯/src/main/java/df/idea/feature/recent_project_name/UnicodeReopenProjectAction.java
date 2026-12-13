// 2026-12-14 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.recent_project_name;
import com.intellij.ide.RecentProjectsManager;
import com.intellij.ide.RecentProjectsManagerBase;
import com.intellij.ide.ReopenProjectAction;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-14
// "Restore supplementary Unicode characters in Recent Projects names":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/11
public final class UnicodeReopenProjectAction extends ReopenProjectAction {
	private static final Logger LOG = Logger.getInstance(UnicodeReopenProjectAction.class);
	private final Function<String, String> displayNameSupplier;
	private final String unicodeDisplayName;
	/**
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#resolveAction(String, String, String, Supplier, Function, BiFunction, Supplier, Supplier)}
	 */
	UnicodeReopenProjectAction(
		@NotNull String projectPath,
		@Nullable String projectName,
		@Nullable String menuDisplayName,
		@NotNull String unicodeDisplayName,
		@Nullable String branchName,
		@Nullable Long activationTimestamp
	) {
		this(
			projectPath,
			projectName,
			menuDisplayName,
			unicodeDisplayName,
			branchName,
			activationTimestamp,
			UnicodeReopenProjectAction::lookupManagerDisplayName
		);
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testReopenActionPreservesUnicodeAndExplicitDisplayName()}
	 */
	UnicodeReopenProjectAction(
		@NotNull String projectPath,
		@Nullable String projectName,
		@Nullable String menuDisplayName,
		@NotNull String unicodeDisplayName,
		@Nullable String branchName,
		@Nullable Long activationTimestamp,
		@NotNull Function<String, String> displayNameSupplier
	) {
		super(projectPath, projectName, menuDisplayName, branchName, activationTimestamp);
		this.unicodeDisplayName = unicodeDisplayName;
		this.displayNameSupplier = displayNameSupplier;
	}
	/**
	 * - @used-by {@link IdeRecentProjectNameIntegrationTest#verifyEndToEndRecoveryFromPlatformJdomUtilDamage()}
	 * - @used-by {@link RecentProjectNameCoreTest#testProviderRestoresStrippedNamesAndDisambiguatesDuplicates()}
	 * - @used-by {@link RecentProjectNameCoreTest#testReopenActionPreservesUnicodeAndExplicitDisplayName()}
	 * - @used-by {@link ReopenProjectAction#getProjectNameToDisplay()}
	 * @see ReopenProjectAction#getProjectNameToDisplay()
	 */
	@Override
	public @NotNull String getProjectNameToDisplay() {
		String explicit = displayNameSupplier.apply(getProjectPath());
		String r;
		if (null != explicit && !explicit.isBlank()) {
			r = explicit;
		}
		else {
			r = unicodeDisplayName;
		}
		return r;
	}
	/**
	 * - @used-by {@link UnicodeReopenProjectAction#UnicodeReopenProjectAction(String, String, String, String, String, Long)}
	 */
	private static @Nullable String lookupManagerDisplayName(@NotNull String projectPath) {
		String r = null;
		if (null != ApplicationManager.getApplication()) {
			try {
				RecentProjectsManager manager = RecentProjectsManager.getInstance();
				if (manager instanceof RecentProjectsManagerBase baseManager) {
					r = baseManager.getDisplayName(projectPath);
				}
			}
			catch (LinkageError | RuntimeException e) {
				LOG.debug("Unable to query RecentProjectsManagerBase displayName", e);
			}
		}
		return r;
	}
}
