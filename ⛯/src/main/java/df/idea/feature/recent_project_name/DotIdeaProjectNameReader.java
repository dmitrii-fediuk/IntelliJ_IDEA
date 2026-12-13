// 2026-12-14 Dmitrii Fediuk https://github.com/dmitrii-fediuk
package df.idea.feature.recent_project_name;
import com.intellij.openapi.util.text.StringUtil;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// 2026-12-14
// "Restore supplementary Unicode characters in Recent Projects names":
// https://github.com/dmitrii-fediuk/IntelliJ_IDEA/issues/11
public final class DotIdeaProjectNameReader {
	static final long MISSING_CACHE_TTL_NANOS = 2_000_000_000L;
	private static final int MAX_CACHE_ENTRIES = 1024;
	private static final char UTF8_BOM = '\uFEFF';
	private final ConcurrentHashMap<String, CacheEntry> cache = new ConcurrentHashMap<>();
	private final LongSupplier clockNanos;
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testProviderRestoresStrippedNamesAndDisambiguatesDuplicates()}
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderUnicodeNormalizationAndCache()}
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#UnicodeRecentProjectListActionProvider()}
	 */
	public DotIdeaProjectNameReader() {
		this(System::nanoTime);
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderNegativeCacheAndBounds()}
	 */
	DotIdeaProjectNameReader(@NotNull LongSupplier clockNanos) {
		this.clockNanos = clockNanos;
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderUnicodeNormalizationAndCache()}
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#resolveAction(String, String, String, Supplier, Function, BiFunction, Supplier, Supplier)}
	 */
	public static boolean containsNonBmp(@Nullable String text) {
		boolean r = false;
		if (null != text) {
			for (int i = 0; i < text.length(); ) {
				int cp = text.codePointAt(i);
				if (0xFFFF < cp) {
					r = true;
					break;
				}
				i += Character.charCount(cp);
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link DotIdeaProjectNameReader#readProjectName(String)}
	 */
	private static @Nullable String normalizeProjectName(@Nullable String rawLine) {
		String r = null;
		if (null != rawLine) {
			String s = !rawLine.isEmpty() && UTF8_BOM == rawLine.charAt(0) ? rawLine.substring(1) : rawLine;
			s = StringUtil.removeHtmlTags(s, true);
			if (!s.isBlank()) {
				r = s.trim();
			}
		}
		return r;
	}
	/**
	 * - @used-by {@link DotIdeaProjectNameReader#readProjectName(String)}
	 */
	private void putBounded(@NotNull String projectPath, @NotNull CacheEntry entry) {
		if (MAX_CACHE_ENTRIES <= cache.size() && !cache.containsKey(projectPath)) {
			cache.clear();
		}
		cache.put(projectPath, entry);
	}
	/**
	 * - @used-by {@link DotIdeaProjectNameReader#readProjectName(String)}
	 */
	private static @Nullable String readFirstLineUtf8(@NotNull Path nameFile) throws IOException {
		String r;
		try (BufferedReader reader = Files.newBufferedReader(nameFile, StandardCharsets.UTF_8)) {
			r = reader.readLine();
		}
		return r;
	}
	/**
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderNegativeCacheAndBounds()}
	 * - @used-by {@link RecentProjectNameCoreTest#testReaderUnicodeNormalizationAndCache()}
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#isResolvedNameDistinct(String, String, String, Supplier, Function)}
	 * - @used-by {@link UnicodeRecentProjectListActionProvider#resolveAction(String, String, String, Supplier, Function, BiFunction, Supplier, Supplier)}
	 */
	public @Nullable String readProjectName(@Nullable String projectPath) {
		String r = null;
		if (null != projectPath && !projectPath.isBlank()) {
			long now = clockNanos.getAsLong();
			CacheEntry cached = cache.get(projectPath);
			if (null != cached && cached.missing && MISSING_CACHE_TTL_NANOS > now - cached.checkedAtNanos) {
				r = null;
			}
			else {
				try {
					Path nameFile = Path.of(projectPath).resolve(".idea").resolve(".name");
					if (!Files.isRegularFile(nameFile)) {
						putBounded(projectPath, CacheEntry.missing(now));
					}
					else {
						BasicFileAttributes attrs = Files.readAttributes(nameFile, BasicFileAttributes.class);
						FileTime mtime = attrs.lastModifiedTime();
						long size = attrs.size();
						if (null != cached && !cached.missing && size == cached.fileSize && mtime.equals(cached.lastModifiedTime)) {
							r = cached.resolvedName;
						}
						else {
							String resolved = normalizeProjectName(readFirstLineUtf8(nameFile));
							putBounded(projectPath, CacheEntry.present(mtime, size, resolved));
							r = resolved;
						}
					}
				}
				catch (IOException | InvalidPathException | SecurityException e) {
					putBounded(projectPath, CacheEntry.missing(now));
				}
			}
		}
		return r;
	}
	private static final class CacheEntry {
		final long checkedAtNanos;
		final long fileSize;
		final @Nullable FileTime lastModifiedTime;
		final boolean missing;
		final @Nullable String resolvedName;
		/**
		 * - @used-by {@link DotIdeaProjectNameReader.CacheEntry#missing(long)}
		 * - @used-by {@link DotIdeaProjectNameReader.CacheEntry#present(FileTime, long, String)}
		 */
		private CacheEntry(
			boolean missing,
			long checkedAtNanos,
			@Nullable FileTime lastModifiedTime,
			long fileSize,
			@Nullable String resolvedName
		) {
			this.missing = missing;
			this.checkedAtNanos = checkedAtNanos;
			this.lastModifiedTime = lastModifiedTime;
			this.fileSize = fileSize;
			this.resolvedName = resolvedName;
		}
		/**
		 * - @used-by {@link DotIdeaProjectNameReader#readProjectName(String)}
		 */
		static @NotNull CacheEntry missing(long checkedAtNanos) {
			return new CacheEntry(true, checkedAtNanos, null, 0L, null);
		}
		/**
		 * - @used-by {@link DotIdeaProjectNameReader#readProjectName(String)}
		 */
		static @NotNull CacheEntry present(
			@NotNull FileTime lastModifiedTime,
			long fileSize,
			@Nullable String resolvedName
		) {
			return new CacheEntry(false, 0L, lastModifiedTime, fileSize, resolvedName);
		}
	}
}
