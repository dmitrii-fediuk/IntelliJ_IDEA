// 2026-12-14 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.recent_project_name;
import com.intellij.ide.RecentProjectListActionProvider;
import com.intellij.ide.RecentProjectsManagerBase;
import com.intellij.ide.ReopenProjectAction;
import com.intellij.openapi.util.JDOMUtil;
import com.intellij.openapi.util.io.FileUtilRt;
import df.idea.support.Assertions;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
// 2026-12-14
// "Restore supplementary Unicode characters in Recent Projects names":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/11
public final class IdeRecentProjectNameIntegrationTest {
	private static final Assertions A = new Assertions();
	private static final String BOOK = "\uD83D\uDD6E";
	/**
	 * - @used-by build.ps1
	 */
	public static void main(String[] args) throws Exception {
		verifyNoHardInternalReferencesInProductionBytecode();
		verifyCreateOpenActionOverrideMatchesPlatformSignature();
		verifyEndToEndRecoveryFromPlatformJdomUtilDamage();
		System.out.println("IDE_RECENT_PROJECT_NAME_INTEGRATION_PASSED=" + A.passedCount() + " assertions");
	}
	/**
	 * - @used-by {@link IdeRecentProjectNameIntegrationTest#main(String[])}
	 */
	private static void verifyCreateOpenActionOverrideMatchesPlatformSignature() throws Exception {
		Method baseMethod = RecentProjectListActionProvider.class.getDeclaredMethod(
			"createOpenAction",
			String.class,
			Set.class,
			RecentProjectsManagerBase.class
		);
		Method overrideMethod = UnicodeRecentProjectListActionProvider.class.getDeclaredMethod(
			"createOpenAction",
			String.class,
			Set.class,
			RecentProjectsManagerBase.class
		);
		A.assertEquals(
			"createOpenAction return type matches platform signature",
			baseMethod.getReturnType(),
			overrideMethod.getReturnType()
		);
		A.assertTrue(
			"UnicodeRecentProjectListActionProvider extends RecentProjectListActionProvider",
			RecentProjectListActionProvider.class.isAssignableFrom(UnicodeRecentProjectListActionProvider.class)
		);
		A.assertTrue(
			"UnicodeReopenProjectAction extends ReopenProjectAction",
			ReopenProjectAction.class.isAssignableFrom(UnicodeReopenProjectAction.class)
		);
	}
	/**
	 * - @used-by {@link IdeRecentProjectNameIntegrationTest#main(String[])}
	 */
	private static void verifyEndToEndRecoveryFromPlatformJdomUtilDamage() throws Exception {
		String original = "Project " + BOOK + " 1";
		String damaged = JDOMUtil.removeControlChars(original);
		A.assertEquals("real IDEA JDOMUtil.removeControlChars strips U+1F56E", "Project  1", damaged);
		String onlyBookDamaged = JDOMUtil.removeControlChars(BOOK);
		A.assertEquals("real IDEA JDOMUtil.removeControlChars strips pure non-BMP to empty", "", onlyBookDamaged);
		Path tempProject = Files.createTempDirectory("df-idea-rpn-e2e-");
		try {
			Path dotIdea = tempProject.resolve(".idea");
			Files.createDirectories(dotIdea);
			Files.writeString(dotIdea.resolve(".name"), original, StandardCharsets.UTF_8);
			String projectPath = FileUtilRt.toSystemIndependentName(tempProject.toString());
			UnicodeRecentProjectListActionProvider provider = new UnicodeRecentProjectListActionProvider();
			ReopenProjectAction recovered = provider.resolveAction(
				projectPath,
				null,
				damaged,
				() -> List.of(projectPath),
				p -> damaged,
				(p, distinct) -> null,
				() -> 777L,
				() -> {
					throw new AssertionError("base action supplier must not run when recovering damaged name");
				}
			);
			A.assertEquals("end-to-end recovered menu display name", original, recovered.getProjectDisplayName());
			A.assertEquals("end-to-end recovered popup display name", original, recovered.getProjectNameToDisplay());
		}
		finally {
			Files.deleteIfExists(tempProject.resolve(".idea").resolve(".name"));
			Files.deleteIfExists(tempProject.resolve(".idea"));
			Files.deleteIfExists(tempProject);
		}
	}
	/**
	 * - @used-by {@link IdeRecentProjectNameIntegrationTest#main(String[])}
	 */
	private static void verifyNoHardInternalReferencesInProductionBytecode() throws Exception {
		List<String> classResources = List.of(
			"df/idea/feature/recent_project_name/DotIdeaProjectNameReader.class",
			"df/idea/feature/recent_project_name/UnicodeReopenProjectAction.class",
			"df/idea/feature/recent_project_name/UnicodeRecentProjectListActionProvider.class"
		);
		ClassLoader loader = DotIdeaProjectNameReader.class.getClassLoader();
		for (String resource : classResources) {
			try (InputStream in = loader.getResourceAsStream(resource)) {
				A.assertTrue("bytecode resource exists: " + resource, null != in);
				String latin1 = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
				A.assertTrue("no ApiStatus$Internal reference in " + resource, !latin1.contains("ApiStatus$Internal"));
				A.assertTrue(
					"no ProjectNameOrPathIfNotYetComputed reference in " + resource,
					!latin1.contains("ProjectNameOrPathIfNotYetComputed")
				);
				A.assertTrue(
					"no RecentProjectMetaInfo reference in " + resource,
					!latin1.contains("RecentProjectMetaInfo")
				);
				A.assertTrue(
					"no hard RecentProjectsBranchesProvider descriptor in " + resource,
					!latin1.contains("Lcom/intellij/ide/vcs/RecentProjectsBranchesProvider;")
				);
				A.assertTrue(
					"no @ApiStatus.Internal isBranchNameAllowed reference in " + resource,
					!latin1.contains("isBranchNameAllowed")
				);
			}
		}
	}
}
