package app.gitsync.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.gitsync.R
import app.gitsync.git.FileTypes

@Composable
fun FileIcon(name: String, size: Int = 18) {
    val type = FileTypes.of(name)
    val res = (if (pal().dark) null else lightIcon(type)) ?: icon(type)
    Image(painterResource(res), null, Modifier.size(size.dp))
}

private fun icon(type: String): Int = when (type) {
    "document" -> R.drawable.ft_document
    "typescript" -> R.drawable.ft_typescript
    "typescript-def" -> R.drawable.ft_typescript_def
    "javascript" -> R.drawable.ft_javascript
    "react" -> R.drawable.ft_react
    "react_ts" -> R.drawable.ft_react_ts
    "json" -> R.drawable.ft_json
    "html" -> R.drawable.ft_html
    "css" -> R.drawable.ft_css
    "sass" -> R.drawable.ft_sass
    "markdown" -> R.drawable.ft_markdown
    "readme" -> R.drawable.ft_readme
    "license" -> R.drawable.ft_license
    "changelog" -> R.drawable.ft_changelog
    "contributing" -> R.drawable.ft_contributing
    "yaml" -> R.drawable.ft_yaml
    "toml" -> R.drawable.ft_toml
    "xml" -> R.drawable.ft_xml
    "svg" -> R.drawable.ft_svg
    "kotlin" -> R.drawable.ft_kotlin
    "java" -> R.drawable.ft_java
    "gradle" -> R.drawable.ft_gradle
    "android" -> R.drawable.ft_android
    "jar" -> R.drawable.ft_jar
    "python" -> R.drawable.ft_python
    "rust" -> R.drawable.ft_rust
    "go" -> R.drawable.ft_go
    "c" -> R.drawable.ft_c
    "cpp" -> R.drawable.ft_cpp
    "h" -> R.drawable.ft_h
    "csharp" -> R.drawable.ft_csharp
    "swift" -> R.drawable.ft_swift
    "dart" -> R.drawable.ft_dart
    "php" -> R.drawable.ft_php
    "ruby" -> R.drawable.ft_ruby
    "lua" -> R.drawable.ft_lua
    "vue" -> R.drawable.ft_vue
    "svelte" -> R.drawable.ft_svelte
    "console" -> R.drawable.ft_console
    "powershell" -> R.drawable.ft_powershell
    "nodejs" -> R.drawable.ft_nodejs
    "npm" -> R.drawable.ft_npm
    "yarn" -> R.drawable.ft_yarn
    "pnpm" -> R.drawable.ft_pnpm
    "tsconfig" -> R.drawable.ft_tsconfig
    "next" -> R.drawable.ft_next
    "vite" -> R.drawable.ft_vite
    "webpack" -> R.drawable.ft_webpack
    "babel" -> R.drawable.ft_babel
    "eslint" -> R.drawable.ft_eslint
    "prettier" -> R.drawable.ft_prettier
    "postcss" -> R.drawable.ft_postcss
    "tailwindcss" -> R.drawable.ft_tailwindcss
    "jest" -> R.drawable.ft_jest
    "vitest" -> R.drawable.ft_vitest
    "editorconfig" -> R.drawable.ft_editorconfig
    "git" -> R.drawable.ft_git
    "diff" -> R.drawable.ft_diff
    "docker" -> R.drawable.ft_docker
    "makefile" -> R.drawable.ft_makefile
    "settings" -> R.drawable.ft_settings
    "tune" -> R.drawable.ft_tune
    "lock" -> R.drawable.ft_lock
    "key" -> R.drawable.ft_key
    "certificate" -> R.drawable.ft_certificate
    "database" -> R.drawable.ft_database
    "table" -> R.drawable.ft_table
    "log" -> R.drawable.ft_log
    "image" -> R.drawable.ft_image
    "audio" -> R.drawable.ft_audio
    "video" -> R.drawable.ft_video
    "font" -> R.drawable.ft_font
    "pdf" -> R.drawable.ft_pdf
    "zip" -> R.drawable.ft_zip
    "exe" -> R.drawable.ft_exe
    "word" -> R.drawable.ft_word
    "powerpoint" -> R.drawable.ft_powerpoint
    "graphql" -> R.drawable.ft_graphql
    "proto" -> R.drawable.ft_proto
    "terraform" -> R.drawable.ft_terraform
    "jupyter" -> R.drawable.ft_jupyter
    "scala" -> R.drawable.ft_scala
    "r" -> R.drawable.ft_r
    "perl" -> R.drawable.ft_perl
    "haskell" -> R.drawable.ft_haskell
    "elixir" -> R.drawable.ft_elixir
    "assembly" -> R.drawable.ft_assembly
    "objective-c" -> R.drawable.ft_objective_c
    "zig" -> R.drawable.ft_zig
    "solidity" -> R.drawable.ft_solidity
    "nginx" -> R.drawable.ft_nginx
    "robots" -> R.drawable.ft_robots
    "todo" -> R.drawable.ft_todo
    else -> R.drawable.ft_file
}

private fun lightIcon(type: String): Int? = when (type) {
    "toml" -> R.drawable.ft_toml_light
    "pnpm" -> R.drawable.ft_pnpm_light
    "next" -> R.drawable.ft_next_light
    else -> null
}
