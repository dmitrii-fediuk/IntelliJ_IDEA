# `Recent Project Name` Feature (`df.idea.feature.recent_project_name`)

Restores supplementary Unicode characters outside the Basic Multilingual Plane (`U+10000..U+10FFFF`, such as `🕮` `U+1F56E` or `𝐌` `U+1D40C`) in `Recent Projects`, `File -> Recent Projects`, `Welcome Screen`, `Project Widget`, `Run Anything`, and the Windows Jump List.  
Part of the unified [«Dmitrii Fediuk»](../.md) (`df.idea`) plugin.  

## 1. Problem and Root Cause

1. When `IntelliJ IDEA` serializes `RecentProjectMetaInfo` into `recentProjects.xml`, `frameTitle` is annotated with `@Attribute` and written via `AttributeBinding` without sanitization, whereas `customProjectName` is serialized as `<option name="customProjectName" value="..." />` through `TagBinding.serialize`, which calls `JDOMUtil.removeControlChars(String)`.  
1. `JDOMUtil.removeControlChars` iterates UTF-16 `char` code units (`text.charAt(i)`) and filters them with `!org.jdom.Verifier.isXMLCharacter(c)`, which rejects individual UTF-16 surrogates (`0xD800..0xDFFF`) even though the decoded code point (`U+10000..U+10FFFF`) is a valid XML 1.0 character.  
1. As a result, every supplementary Unicode character is silently stripped from `customProjectName` on disk, and `RecentProjectsManagerBase.getProjectName` returns the stripped string instead of reading `.idea/.name`.  

## 2. Algorithm and Architecture

The feature is isolated in `df.idea.feature.recent_project_name` with zero compile-time references to `@ApiStatus.Internal` APIs:  

1. **Bounded cached `.idea/.name` reader (`DotIdeaProjectNameReader`, Flyweight)**: [DotIdeaProjectNameReader.java](../../⛯/src/main/java/df/idea/feature/recent_project_name/DotIdeaProjectNameReader.java) reads the first UTF-8 line of `<projectPath>/.idea/.name`, strips an optional UTF-8 BOM and HTML tags (`StringUtil.removeHtmlTags(..., true)` matching `JpsPathUtil.normalizeProjectName`), trims whitespace, and caches results in a bounded `ConcurrentHashMap` validated by `(lastModifiedTime, size)` with short-TTL negative caching for missing files.  
1. **Factory Method concrete product (`UnicodeReopenProjectAction`)**: [UnicodeReopenProjectAction.java](../../⛯/src/main/java/df/idea/feature/recent_project_name/UnicodeReopenProjectAction.java) subclasses `ReopenProjectAction` to preserve the intact Unicode name for both `getProjectDisplayName()` (menus and toolbar) and `getProjectNameToDisplay()` (`RecentProjectItem` in `Recent Projects` and `Welcome Screen`) while respecting any explicit non-blank `RecentProjectsManagerBase.getDisplayName(path)`.  
1. **Factory Method / Template Method service override (`UnicodeRecentProjectListActionProvider`)**: [UnicodeRecentProjectListActionProvider.java](../../⛯/src/main/java/df/idea/feature/recent_project_name/UnicodeRecentProjectListActionProvider.java) overrides `com.intellij.ide.RecentProjectListActionProvider` (`overrides="true"`), hooks `createOpenAction` before constructing any base `ReopenProjectAction` (preventing empty-text `Logger.error` on all-non-BMP project names), evaluates `recentProjectManager::getRecentPaths` lazily only on stripped non-BMP mismatches, resolves branches using the true distinctness flag via reflective `com.intellij.recentProjectsBranchesProvider` lookup, and delegates BMP-only or already-intact entries directly to `super.createOpenAction`.  

## 3. Tests

1. [RecentProjectNameCoreTest.java](../../⛯/src/test/java/df/idea/feature/recent_project_name/RecentProjectNameCoreTest.java) — unit tests for `.idea/.name` UTF-8/BOM/HTML normalization, `mtime` and negative-TTL cache invalidation, `UnicodeReopenProjectAction`, lazy `recentPaths` evaluation, pure non-BMP recovery without base construction, and false-duplicate vs. true-duplicate disambiguation.  
1. [IdeRecentProjectNameIntegrationTest.java](../../⛯/src/test/java/df/idea/feature/recent_project_name/IdeRecentProjectNameIntegrationTest.java) — integration verification of zero `@ApiStatus.Internal` bytecode references, `createOpenAction` override signature parity, and end-to-end recovery from real `IntelliJ IDEA` `JDOMUtil.removeControlChars` damage.  
