// 2026-12-14 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.recent_project_name;
import com.intellij.ide.ReopenProjectAction;
import com.intellij.openapi.util.io.FileUtilRt;
import df.idea.support.Assertions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
// 2026-12-14
// "Restore supplementary Unicode characters in Recent Projects names":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/11
public final class RecentProjectNameCoreTest {
	private static final Assertions A = new Assertions();
	private static final String BOOK = "\uD83D\uDD6E";
	private static final String BLUE_BOOK = "\uD83D\uDCD8";
	private static final String MATH_M = "\uD835\uDC0C";
	/**
	 * - @used-by build.ps1
	 */
	public static void main(String[] args) throws Exception {
		testReaderUnicodeNormalizationAndCache();
		testReaderNegativeCacheAndBounds();
		testReopenActionPreservesUnicodeAndExplicitDisplayName();
		testProviderRestoresStrippedNamesAndDisambiguatesDuplicates();
		System.out.println("RECENT_PROJECT_NAME_CORE_TESTS_PASSED=" + A.passedCount() + " assertions");
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testProviderRestoresStrippedNamesAndDisambiguatesDuplicates()}
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderNegativeCacheAndBounds()}
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderUnicodeNormalizationAndCache()}
	 */
	private static void deleteTree(Path root) throws IOException {
		if (Files.exists(root)) {
			try (var stream = Files.walk(root)) {
				List<Path> paths = stream.sorted((a, b) -> b.compareTo(a)).toList();
				for (Path p : paths) {
					Files.deleteIfExists(p);
				}
			}
		}
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#main(String[])}
	 */
	private static void testProviderRestoresStrippedNamesAndDisambiguatesDuplicates() throws Exception {
		Path tempRoot = Files.createTempDirectory("df-idea-rpn-provider-");
		try {
			Path projBook1 = tempRoot.resolve("proj-1");
			Path projBlueBook1 = tempRoot.resolve("proj-2");
			Path projBook1Dup = tempRoot.resolve("proj-3");
			Path projMathM = tempRoot.resolve("proj-4");
			Path projBmp = tempRoot.resolve("proj-5");
			Path projOnlyBook = tempRoot.resolve("proj-6");
			writeDotIdeaName(projBook1, "NGP " + BOOK + " 1");
			writeDotIdeaName(projBlueBook1, "NGP " + BLUE_BOOK + " 1");
			writeDotIdeaName(projMathM, "NGP \u26EF " + MATH_M);
			writeDotIdeaName(projBmp, "NGP \uA66E\u2C0F \u227B");
			writeDotIdeaName(projOnlyBook, BOOK);
			String pBook1 = FileUtilRt.toSystemIndependentName(projBook1.toString());
			String pBlue1 = FileUtilRt.toSystemIndependentName(projBlueBook1.toString());
			String pMathM = FileUtilRt.toSystemIndependentName(projMathM.toString());
			String pBmp = FileUtilRt.toSystemIndependentName(projBmp.toString());
			String pOnlyBook = FileUtilRt.toSystemIndependentName(projOnlyBook.toString());
			Map<String, String> storedNames = new LinkedHashMap<>();
			storedNames.put(pBook1, "NGP  1");
			storedNames.put(pBlue1, "NGP  1");
			storedNames.put(pMathM, "NGP \u26EF ");
			storedNames.put(pBmp, "NGP \uA66E\u2C0F \u227B");
			storedNames.put(pOnlyBook, "");
			DotIdeaProjectNameReader reader = new DotIdeaProjectNameReader();
			UnicodeRecentProjectListActionProvider provider = new UnicodeRecentProjectListActionProvider(reader);
			AtomicInteger baseCalls = new AtomicInteger();
			AtomicInteger recentPathsCalls = new AtomicInteger();
			AtomicBoolean lastBranchDistinct = new AtomicBoolean(false);
			ReopenProjectAction resolvedBook1 = provider.resolveAction(
				pBook1,
				null,
				"NGP  1",
				() -> {
					recentPathsCalls.incrementAndGet();
					return List.copyOf(storedNames.keySet());
				},
				storedNames::get,
				(p, distinct) -> {
					lastBranchDistinct.set(distinct);
					return "main";
				},
				() -> 1001L,
				() -> {
					baseCalls.incrementAndGet();
					return new ReopenProjectAction(pBook1, "NGP  1", FileUtilRt.toSystemDependentName(pBook1), null, 1001L);
				}
			);
			A.assertTrue("restored false-duplicate book project wraps action", resolvedBook1 instanceof UnicodeReopenProjectAction);
			A.assertEquals("restoration does not invoke base action supplier", 0, baseCalls.get());
			A.assertEquals("false-duplicate branch lookup receives distinct=true", true, lastBranchDistinct.get());
			A.assertEquals("false-duplicate menu display name restored to NGP book 1", "NGP " + BOOK + " 1  [main]", resolvedBook1.getProjectDisplayName());
			A.assertEquals("false-duplicate popup display name restored to NGP book 1", "NGP " + BOOK + " 1", resolvedBook1.getProjectNameToDisplay());
			A.assertEquals("branch preserved", "main", resolvedBook1.getBranchName());
			A.assertEquals("activation timestamp preserved", Long.valueOf(1001L), resolvedBook1.getActivationTimestamp());
			ReopenProjectAction resolvedOnlyBook = provider.resolveAction(
				pOnlyBook,
				null,
				"",
				() -> List.copyOf(storedNames.keySet()),
				storedNames::get,
				(p, distinct) -> null,
				() -> 1006L,
				() -> {
					baseCalls.incrementAndGet();
					throw new AssertionError("base action supplier must not run for stripped empty name");
				}
			);
			A.assertEquals("all-non-BMP name stripped to empty recovers without calling base", BOOK, resolvedOnlyBook.getProjectDisplayName());
			A.assertEquals("all-non-BMP popup display recovers without calling base", BOOK, resolvedOnlyBook.getProjectNameToDisplay());
			ReopenProjectAction resolvedMathM = provider.resolveAction(
				pMathM,
				null,
				"NGP \u26EF ",
				() -> List.copyOf(storedNames.keySet()),
				storedNames::get,
				(p, distinct) -> null,
				() -> 1002L,
				() -> new ReopenProjectAction(pMathM, "NGP \u26EF ", "NGP \u26EF ", null, 1002L)
			);
			A.assertEquals("math M display name restored", "NGP \u26EF " + MATH_M, resolvedMathM.getProjectDisplayName());
			A.assertEquals("math M popup display name restored", "NGP \u26EF " + MATH_M, resolvedMathM.getProjectNameToDisplay());
			int callsBeforeBmp = recentPathsCalls.get();
			ReopenProjectAction baseBmp = new ReopenProjectAction(pBmp, "NGP \uA66E\u2C0F \u227B", "NGP \uA66E\u2C0F \u227B", null, 1003L);
			ReopenProjectAction resolvedBmp = provider.resolveAction(
				pBmp,
				null,
				"NGP \uA66E\u2C0F \u227B",
				() -> {
					recentPathsCalls.incrementAndGet();
					return List.copyOf(storedNames.keySet());
				},
				storedNames::get,
				(p, distinct) -> null,
				() -> 1003L,
				() -> baseBmp
			);
			A.assertTrue("BMP-only project returns base action unchanged", baseBmp == resolvedBmp);
			A.assertEquals("BMP-only project never evaluates lazy recentPathsSupplier", callsBeforeBmp, recentPathsCalls.get());
			ReopenProjectAction baseExplicit = new ReopenProjectAction(pBook1, "NGP  1", "Custom Explicit", null, 1004L);
			ReopenProjectAction resolvedExplicit = provider.resolveAction(
				pBook1,
				"Custom Explicit",
				"NGP  1",
				() -> {
					recentPathsCalls.incrementAndGet();
					return List.copyOf(storedNames.keySet());
				},
				storedNames::get,
				(p, distinct) -> null,
				() -> 1004L,
				() -> baseExplicit
			);
			A.assertTrue("explicit displayName returns base action unchanged", baseExplicit == resolvedExplicit);
			A.assertEquals("explicit displayName never evaluates lazy recentPathsSupplier", callsBeforeBmp, recentPathsCalls.get());
			ReopenProjectAction baseAlreadyIntact = new ReopenProjectAction(pBook1, "NGP " + BOOK + " 1", "NGP " + BOOK + " 1", null, 1005L);
			ReopenProjectAction resolvedIntact = provider.resolveAction(
				pBook1,
				null,
				"NGP " + BOOK + " 1",
				() -> {
					recentPathsCalls.incrementAndGet();
					return List.copyOf(storedNames.keySet());
				},
				storedNames::get,
				(p, distinct) -> null,
				() -> 1005L,
				() -> baseAlreadyIntact
			);
			A.assertTrue("already-intact non-BMP stored name returns base action unchanged", baseAlreadyIntact == resolvedIntact);
			A.assertEquals("already-intact non-BMP name never evaluates lazy recentPathsSupplier", callsBeforeBmp, recentPathsCalls.get());
			writeDotIdeaName(projBook1Dup, "NGP " + BOOK + " 1");
			String pBook1Dup = FileUtilRt.toSystemIndependentName(projBook1Dup.toString());
			storedNames.put(pBook1Dup, "NGP  1");
			ReopenProjectAction resolvedTrueDup = provider.resolveAction(
				pBook1,
				null,
				"NGP  1",
				() -> List.copyOf(storedNames.keySet()),
				storedNames::get,
				(p, distinct) -> {
					lastBranchDistinct.set(distinct);
					return "main";
				},
				() -> 1001L,
				() -> new ReopenProjectAction(pBook1, "NGP  1", FileUtilRt.toSystemDependentName(pBook1), "main", 1001L)
			);
			A.assertEquals("true duplicate branch lookup receives distinct=false", false, lastBranchDistinct.get());
			A.assertEquals(
				"true duplicate menu display falls back to system-dependent path",
				FileUtilRt.toSystemDependentName(pBook1) + "  [main]",
				resolvedTrueDup.getProjectDisplayName()
			);
			A.assertEquals(
				"true duplicate popup display still shows intact Unicode name",
				"NGP " + BOOK + " 1",
				resolvedTrueDup.getProjectNameToDisplay()
			);
		}
		finally {
			deleteTree(tempRoot);
		}
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#main(String[])}
	 */
	private static void testReaderNegativeCacheAndBounds() throws Exception {
		Path tempRoot = Files.createTempDirectory("df-idea-rpn-negcache-");
		try {
			AtomicLong clock = new AtomicLong(1_000_000_000L);
			DotIdeaProjectNameReader reader = new DotIdeaProjectNameReader(clock::get);
			Path proj = tempRoot.resolve("initially-missing");
			A.assertEquals("initially missing .name returns null", null, reader.readProjectName(proj.toString()));
			writeDotIdeaName(proj, "NGP " + BOOK + " 7");
			clock.addAndGet(DotIdeaProjectNameReader.MISSING_CACHE_TTL_NANOS / 2L);
			A.assertEquals("within negative-cache TTL returns cached null without re-statting", null, reader.readProjectName(proj.toString()));
			clock.addAndGet(DotIdeaProjectNameReader.MISSING_CACHE_TTL_NANOS);
			A.assertEquals("after negative-cache TTL reads newly created .name", "NGP " + BOOK + " 7", reader.readProjectName(proj.toString()));
		}
		finally {
			deleteTree(tempRoot);
		}
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#main(String[])}
	 */
	private static void testReaderUnicodeNormalizationAndCache() throws Exception {
		Path tempRoot = Files.createTempDirectory("df-idea-rpn-reader-");
		try {
			DotIdeaProjectNameReader reader = new DotIdeaProjectNameReader();
			Path proj = tempRoot.resolve("sample");
			writeDotIdeaName(proj, "\uFEFF  <b>NGP " + BOOK + " 1</b>  \nsecond line ignored\n");
			A.assertEquals("strips BOM, HTML tags, trailing lines", "NGP " + BOOK + " 1", reader.readProjectName(proj.toString()));
			A.assertTrue("detects non-BMP book character", DotIdeaProjectNameReader.containsNonBmp("NGP " + BOOK + " 1"));
			A.assertTrue("rejects BMP-only string as non-BMP", !DotIdeaProjectNameReader.containsNonBmp("NGP \uA66E\u2C0F \u227B"));
			A.assertEquals("cache hit returns same value", "NGP " + BOOK + " 1", reader.readProjectName(proj.toString()));
			Path nameFile = proj.resolve(".idea").resolve(".name");
			Files.writeString(nameFile, "NGP " + BOOK + " 9", StandardCharsets.UTF_8);
			Files.setLastModifiedTime(nameFile, FileTime.from(Instant.now().plusSeconds(10)));
			A.assertEquals("cache invalidates on mtime change", "NGP " + BOOK + " 9", reader.readProjectName(proj.toString()));
			Path emptyProj = tempRoot.resolve("blank");
			writeDotIdeaName(emptyProj, "   \t  ");
			A.assertEquals("blank .name returns null", null, reader.readProjectName(emptyProj.toString()));
			Path missingProj = tempRoot.resolve("missing");
			A.assertEquals("missing .name returns null", null, reader.readProjectName(missingProj.toString()));
			A.assertEquals("invalid path syntax returns null safely", null, reader.readProjectName("bad\u0000path"));
			Path dirAsName = tempRoot.resolve("dir-as-name").resolve(".idea").resolve(".name");
			Files.createDirectories(dirAsName);
			A.assertEquals("directory named .name returns null", null, reader.readProjectName(tempRoot.resolve("dir-as-name").toString()));
		}
		finally {
			deleteTree(tempRoot);
		}
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#main(String[])}
	 */
	private static void testReopenActionPreservesUnicodeAndExplicitDisplayName() {
		UnicodeReopenProjectAction action = new UnicodeReopenProjectAction(
			"C:/work/demo",
			"NGP " + BOOK + " 1",
			"NGP " + BOOK + " 1",
			"NGP " + BOOK + " 1",
			null,
			42L,
			path -> null
		);
		A.assertEquals("getProjectDisplayName returns intact Unicode name", "NGP " + BOOK + " 1", action.getProjectDisplayName());
		A.assertEquals("getProjectNameToDisplay returns intact Unicode name", "NGP " + BOOK + " 1", action.getProjectNameToDisplay());
		A.assertEquals("getActivationTimestamp returns timestamp", Long.valueOf(42L), action.getActivationTimestamp());
		UnicodeReopenProjectAction overridden = new UnicodeReopenProjectAction(
			"C:/work/demo",
			"NGP " + BOOK + " 1",
			"NGP " + BOOK + " 1",
			"NGP " + BOOK + " 1",
			null,
			42L,
			path -> "Explicit Display"
		);
		A.assertEquals("explicit manager displayName wins in getProjectNameToDisplay", "Explicit Display", overridden.getProjectNameToDisplay());
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testProviderRestoresStrippedNamesAndDisambiguatesDuplicates()}
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderNegativeCacheAndBounds()}
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderUnicodeNormalizationAndCache()}
	 */
	private static void writeDotIdeaName(Path projectDir, String content) throws IOException {
		Path dotIdea = projectDir.resolve(".idea");
		Files.createDirectories(dotIdea);
		Files.writeString(dotIdea.resolve(".name"), content, StandardCharsets.UTF_8);
	}
}
