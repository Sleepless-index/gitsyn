// Generated from material-icon-theme 5.41.0 (MIT). One "icon:key,key" entry per line.
package app.gitsync.git

/** Picks an icon for a file the way the VS Code icon theme does: exact name first, then the longest extension. */
object FileTypes {
    private fun parse(table: String): Map<String, String> = buildMap {
        for (line in table.lineSequence()) {
            val icon = line.substringBefore(':')
            line.substringAfter(':').split(',').forEach { put(it, icon) }
        }
    }

    private val names by lazy { parse(NAMES) }
    private val extensions by lazy { parse(EXTENSIONS) }

    fun of(fileName: String): String {
        val n = fileName.substringAfterLast('/').lowercase()
        names[n]?.let { return it }
        var dot = n.indexOf('.')
        while (dot >= 0) {
            extensions[n.substring(dot + 1)]?.let { return it }
            dot = n.indexOf('.', dot + 1)
        }
        return "file"
    }

    private const val NAMES = """android:androidmanifest.xml
babel:.babel-plugin-macrosrc,.babel-plugin-macrosrc.cjs,.babel-plugin-macrosrc.cts,.babel-plugin-macrosrc.js,.babel-plugin-macrosrc.json,.babel-plugin-macrosrc.json5,.babel-plugin-macrosrc.jsonc,.babel-plugin-macrosrc.mjs,.babel-plugin-macrosrc.mts,.babel-plugin-macrosrc.toml,.babel-plugin-macrosrc.ts,.babel-plugin-macrosrc.yaml,.babel-plugin-macrosrc.yml,.babelrc,.babelrc.cjs,.babelrc.cts,.babelrc.js,.babelrc.json,.babelrc.json5,.babelrc.jsonc,.babelrc.mjs,.babelrc.mts,.babelrc.toml,.babelrc.ts,.babelrc.yaml,.babelrc.yml,.config/babel-plugin-macrosrc,.config/babel-plugin-macrosrc.cjs,.config/babel-plugin-macrosrc.cts,.config/babel-plugin-macrosrc.js,.config/babel-plugin-macrosrc.json,.config/babel-plugin-macrosrc.json5,.config/babel-plugin-macrosrc.jsonc,.config/babel-plugin-macrosrc.mjs,.config/babel-plugin-macrosrc.mts,.config/babel-plugin-macrosrc.toml,.config/babel-plugin-macrosrc.ts,.config/babel-plugin-macrosrc.yaml,.config/babel-plugin-macrosrc.yml,.config/babelrc,.config/babelrc.cjs,.config/babelrc.cts,.config/babelrc.js,.config/babelrc.json,.config/babelrc.json5,.config/babelrc.jsonc,.config/babelrc.mjs,.config/babelrc.mts,.config/babelrc.toml,.config/babelrc.ts,.config/babelrc.yaml,.config/babelrc.yml,babel-plugin-macros.config.cjs,babel-plugin-macros.config.cts,babel-plugin-macros.config.js,babel-plugin-macros.config.json,babel-plugin-macros.config.json5,babel-plugin-macros.config.jsonc,babel-plugin-macros.config.mjs,babel-plugin-macros.config.mts,babel-plugin-macros.config.toml,babel-plugin-macros.config.ts,babel-plugin-macros.config.yaml,babel-plugin-macros.config.yml,babel-transform.js,babel.config.cjs,babel.config.cts,babel.config.js,babel.config.json,babel.config.json5,babel.config.jsonc,babel.config.mjs,babel.config.mts,babel.config.toml,babel.config.ts,babel.config.yaml,babel.config.yml
changelog:changelog,changelog.md,changelog.rst,changelog.txt,changes,changes.md,changes.rst,changes.txt
console:.envrc,.hushlogin,apkbuild,bashrc_apple_terminal,commit-msg,pkgbuild,post-merge,pre-commit,pre-push,zlogin,zlogout,zprofile,zshenv,zshrc,zshrc_apple_terminal
contributing:contributing,contributing.md,contributing.rst,contributing.txt
dart:.pubignore
docker:compose.alpha.yaml,compose.alpha.yml,compose.beta.yaml,compose.beta.yml,compose.ci.yaml,compose.ci.yml,compose.dev.yaml,compose.dev.yml,compose.development.yaml,compose.development.yml,compose.local.yaml,compose.local.yml,compose.override.yaml,compose.override.yml,compose.prod.yaml,compose.prod.yml,compose.production.yaml,compose.production.yml,compose.stage.yaml,compose.stage.yml,compose.staging.yaml,compose.staging.yml,compose.test.yaml,compose.test.yml,compose.testing.yaml,compose.testing.yml,compose.web.yaml,compose.web.yml,compose.worker.yaml,compose.worker.yml,compose.yaml,compose.yml,containerfile,containerfile.alpha,containerfile.beta,containerfile.ci,containerfile.dev,containerfile.development,containerfile.local,containerfile.prod,containerfile.production,containerfile.stage,containerfile.staging,containerfile.test,containerfile.testing,containerfile.web,containerfile.worker,docker-compose.alpha.yaml,docker-compose.alpha.yml,docker-compose.beta.yaml,docker-compose.beta.yml,docker-compose.ci.yaml,docker-compose.ci.yml,docker-compose.dev.yaml,docker-compose.dev.yml,docker-compose.development.yaml,docker-compose.development.yml,docker-compose.local.yaml,docker-compose.local.yml,docker-compose.override.yaml,docker-compose.override.yml,docker-compose.prod.yaml,docker-compose.prod.yml,docker-compose.production.yaml,docker-compose.production.yml,docker-compose.stage.yaml,docker-compose.stage.yml,docker-compose.staging.yaml,docker-compose.staging.yml,docker-compose.test.yaml,docker-compose.test.yml,docker-compose.testing.yaml,docker-compose.testing.yml,docker-compose.web.yaml,docker-compose.web.yml,docker-compose.worker.yaml,docker-compose.worker.yml,docker-compose.yaml,docker-compose.yml,dockerfile,dockerfile.alpha,dockerfile.beta,dockerfile.ci,dockerfile.dev,dockerfile.development,dockerfile.local,dockerfile.prod,dockerfile.production,dockerfile.stage,dockerfile.staging,dockerfile.test,dockerfile.testing,dockerfile.web,dockerfile.windows,dockerfile.worker
editorconfig:.ecrc,.editorconfig,.editorconfig-checker.json
eslint:.config/eslintrc,.config/eslintrc.cjs,.config/eslintrc.cts,.config/eslintrc.js,.config/eslintrc.json,.config/eslintrc.json5,.config/eslintrc.jsonc,.config/eslintrc.mjs,.config/eslintrc.mts,.config/eslintrc.toml,.config/eslintrc.ts,.config/eslintrc.yaml,.config/eslintrc.yml,.eslintcache,.eslintignore,.eslintrc,.eslintrc-jsdoc.js,.eslintrc-md.js,.eslintrc.base.json,.eslintrc.cjs,.eslintrc.cts,.eslintrc.js,.eslintrc.json,.eslintrc.json5,.eslintrc.jsonc,.eslintrc.mjs,.eslintrc.mts,.eslintrc.toml,.eslintrc.ts,.eslintrc.yaml,.eslintrc.yml,eslint-options.js,eslint.config.cjs,eslint.config.cts,eslint.config.js,eslint.config.json,eslint.config.json5,eslint.config.jsonc,eslint.config.mjs,eslint.config.mts,eslint.config.toml,eslint.config.ts,eslint.config.yaml,eslint.config.yml
git:.git,.git-blame-ignore,.git-blame-ignore-revs,.git-for-windows-updater,.gitattributes,.gitattributes-global,.gitattributes_global,.gitconfig,.gitignore,.gitignore-global,.gitignore_global,.gitinclude,.gitkeep,.gitmessage,.gitmodules,.gitpreserve,.keep,commit_editmsg,git-history,git-rebase-todo,merge_msg
gradle:gradle-wrapper.properties,gradle.properties,gradlew,gradlew.bat
graphql:.config/graphqlrc,.config/graphqlrc.cjs,.config/graphqlrc.cts,.config/graphqlrc.js,.config/graphqlrc.json,.config/graphqlrc.json5,.config/graphqlrc.jsonc,.config/graphqlrc.mjs,.config/graphqlrc.mts,.config/graphqlrc.toml,.config/graphqlrc.ts,.config/graphqlrc.yaml,.config/graphqlrc.yml,.graphqlconfig,.graphqlrc,.graphqlrc.cjs,.graphqlrc.cts,.graphqlrc.js,.graphqlrc.json,.graphqlrc.json5,.graphqlrc.jsonc,.graphqlrc.mjs,.graphqlrc.mts,.graphqlrc.toml,.graphqlrc.ts,.graphqlrc.yaml,.graphqlrc.yml,graphql.config.cjs,graphql.config.cts,graphql.config.js,graphql.config.json,graphql.config.json5,graphql.config.jsonc,graphql.config.mjs,graphql.config.mts,graphql.config.toml,graphql.config.ts,graphql.config.yaml,graphql.config.yml
javascript:jakefile
jest:.jestrc,.jestrc.js,.jestrc.json,jest-e2e.config.cjs,jest-e2e.config.cts,jest-e2e.config.js,jest-e2e.config.json,jest-e2e.config.mjs,jest-e2e.config.mts,jest-e2e.config.ts,jest-e2e.json,jest-github-actions-reporter.js,jest-preset.cjs,jest-preset.js,jest-preset.json,jest-preset.mjs,jest-unit.config.js,jest.config.cjs,jest.config.cts,jest.config.js,jest.config.json,jest.config.mjs,jest.config.mts,jest.config.ts,jest.e2e.config.cjs,jest.e2e.config.cts,jest.e2e.config.js,jest.e2e.config.json,jest.e2e.config.mjs,jest.e2e.config.mts,jest.e2e.config.ts,jest.e2e.json,jest.json,jest.preset.cjs,jest.preset.js,jest.preset.json,jest.preset.mjs,jest.setup.js,jest.setup.ts,jest.teardown.js
json:.esformatter,.jsbeautifyrc,.jscsrc,.jshintrc,.whitesource,cdp.pid,composer.lock
key:.htpasswd,.secrets,sha256sums
license:copying,copying.md,copying.rst,copying.txt,copyright,copyright.md,copyright.rst,copyright.txt,licence,licence-agpl,licence-apache,licence-bsd,licence-gpl,licence-lgpl,licence-mit,licence.md,licence.rst,licence.txt,license,license-agpl,license-apache,license-bsd,license-gpl,license-lgpl,license-mit,license.md,license.rst,license.txt
lock:security,security.md,security.txt
lua:.luacheckrc
makefile:gnumakefile,kbuild,makefile
next:next.config.js,next.config.mjs,next.config.mts,next.config.ts
nginx:nginx.conf
nodejs:.esmrc,.node-version,.nvmrc,package-lock.json,package.json
npm:.npmignore,.npmrc
pnpm:.pnpmfile.cjs,pnpm-lock.yaml,pnpm-workspace.yaml
postcss:.config/postcssrc,.config/postcssrc.cjs,.config/postcssrc.cts,.config/postcssrc.js,.config/postcssrc.json,.config/postcssrc.json5,.config/postcssrc.jsonc,.config/postcssrc.mjs,.config/postcssrc.mts,.config/postcssrc.toml,.config/postcssrc.ts,.config/postcssrc.yaml,.config/postcssrc.yml,.postcssrc,.postcssrc.cjs,.postcssrc.cts,.postcssrc.js,.postcssrc.json,.postcssrc.json5,.postcssrc.jsonc,.postcssrc.mjs,.postcssrc.mts,.postcssrc.toml,.postcssrc.ts,.postcssrc.yaml,.postcssrc.yml,postcss.config.cjs,postcss.config.cts,postcss.config.js,postcss.config.json,postcss.config.json5,postcss.config.jsonc,postcss.config.mjs,postcss.config.mts,postcss.config.toml,postcss.config.ts,postcss.config.yaml,postcss.config.yml
prettier:.config/prettierrc,.config/prettierrc.cjs,.config/prettierrc.cts,.config/prettierrc.js,.config/prettierrc.json,.config/prettierrc.json5,.config/prettierrc.jsonc,.config/prettierrc.mjs,.config/prettierrc.mts,.config/prettierrc.toml,.config/prettierrc.ts,.config/prettierrc.yaml,.config/prettierrc.yml,.prettierignore,.prettierrc,.prettierrc.cjs,.prettierrc.cts,.prettierrc.js,.prettierrc.json,.prettierrc.json5,.prettierrc.jsonc,.prettierrc.mjs,.prettierrc.mts,.prettierrc.toml,.prettierrc.ts,.prettierrc.yaml,.prettierrc.yml,prettier.config.cjs,prettier.config.cts,prettier.config.js,prettier.config.json,prettier.config.json5,prettier.config.jsonc,prettier.config.mjs,prettier.config.mts,prettier.config.toml,prettier.config.ts,prettier.config.yaml,prettier.config.yml
r:.rhistory
readme:readme,readme.md,readme.rst,readme.txt
robots:robots.txt
ruby:.ruby-version,appraisals,berksfile,berksfile.lock,brewfile,capfile,cheffile,dangerfile,deliverfile,guardfile,gymfile,hobofile,matchfile,podfile,puppetfile,rakefile,rantfile,scanfile,snapfile,thorfile
settings:.buildignore,.clang-format,.clang-format-ignore,.clang-tidy,.conf,.jshintignore,.mrconfig,.yardopts,compile_flags.txt,manifest.mf
svelte:svelte.config.cjs,svelte.config.cts,svelte.config.js,svelte.config.mjs,svelte.config.mts,svelte.config.ts
swift:.swift-format,.swift-version,.swiftformat,.xcode-version
tailwindcss:tailwind.config.cjs,tailwind.config.cts,tailwind.config.js,tailwind.config.mjs,tailwind.config.mts,tailwind.config.ts,tailwind.js,tailwind.ts
todo:todo.md,todos.md
tsconfig:tsconfig.app.json,tsconfig.base.json,tsconfig.build.json,tsconfig.cjs.json,tsconfig.client.json,tsconfig.config.json,tsconfig.declaration.json,tsconfig.dev.json,tsconfig.doc.json,tsconfig.e2e.json,tsconfig.editor.json,tsconfig.eslint.json,tsconfig.esm.json,tsconfig.json,tsconfig.lib.json,tsconfig.lib.prod.json,tsconfig.main.json,tsconfig.mjs.json,tsconfig.node.json,tsconfig.paths.json,tsconfig.prod.json,tsconfig.renderer.json,tsconfig.server.json,tsconfig.spec.json,tsconfig.test.json,tsconfig.vitest.json,tsconfig.web.json,tsconfig.webworker.json,tsconfig.worker.json
tune:.dev.vars,.env.alpha,.env.defaults,.env.dev,.env.dev.local,.env.development,.env.development.local,.env.dist,.env.e2e,.env.example,.env.local,.env.preprod,.env.preview,.env.prod,.env.prod.example,.env.prod.local,.env.production,.env.production.example,.env.production.local,.env.qa,.env.qa.local,.env.sample,.env.schema,.env.stage,.env.staging,.env.staging.local,.env.stg,.env.stg.local,.env.template,.env.test,.env.test.example,.env.test.local,.env.testing,.env.uat,.vars
vite:vite.config.cjs,vite.config.cts,vite.config.js,vite.config.mjs,vite.config.mts,vite.config.ts
vitest:vitest.config.cjs,vitest.config.cts,vitest.config.js,vitest.config.mjs,vitest.config.mts,vitest.config.ts,vitest.e2e.config.cjs,vitest.e2e.config.cts,vitest.e2e.config.js,vitest.e2e.config.mjs,vitest.e2e.config.mts,vitest.e2e.config.ts,vitest.unit.config.cjs,vitest.unit.config.cts,vitest.unit.config.js,vitest.unit.config.mjs,vitest.unit.config.mts,vitest.unit.config.ts,vitest.workspace.cjs,vitest.workspace.cts,vitest.workspace.js,vitest.workspace.mjs,vitest.workspace.mts,vitest.workspace.ts
webpack:webpack.base.cjs,webpack.base.cts,webpack.base.js,webpack.base.mjs,webpack.base.mts,webpack.base.ts,webpack.cjs,webpack.client.cjs,webpack.client.cts,webpack.client.js,webpack.client.mjs,webpack.client.mts,webpack.client.ts,webpack.common.cjs,webpack.common.cts,webpack.common.js,webpack.common.mjs,webpack.common.mts,webpack.common.ts,webpack.config.babel.cjs,webpack.config.babel.cts,webpack.config.babel.js,webpack.config.babel.mjs,webpack.config.babel.mts,webpack.config.babel.ts,webpack.config.base.babel.cjs,webpack.config.base.babel.cts,webpack.config.base.babel.js,webpack.config.base.babel.mjs,webpack.config.base.babel.mts,webpack.config.base.babel.ts,webpack.config.base.cjs,webpack.config.base.cts,webpack.config.base.js,webpack.config.base.mjs,webpack.config.base.mts,webpack.config.base.ts,webpack.config.cjs,webpack.config.client.cjs,webpack.config.client.cts,webpack.config.client.js,webpack.config.client.mjs,webpack.config.client.mts,webpack.config.client.ts,webpack.config.coffee,webpack.config.common.babel.cjs,webpack.config.common.babel.cts,webpack.config.common.babel.js,webpack.config.common.babel.mjs,webpack.config.common.babel.mts,webpack.config.common.babel.ts,webpack.config.common.cjs,webpack.config.common.cts,webpack.config.common.js,webpack.config.common.mjs,webpack.config.common.mts,webpack.config.common.ts,webpack.config.cts,webpack.config.dev.babel.cjs,webpack.config.dev.babel.cts,webpack.config.dev.babel.js,webpack.config.dev.babel.mjs,webpack.config.dev.babel.mts,webpack.config.dev.babel.ts,webpack.config.dev.cjs,webpack.config.dev.cts,webpack.config.dev.js,webpack.config.dev.mjs,webpack.config.dev.mts,webpack.config.dev.ts,webpack.config.js,webpack.config.main.cjs,webpack.config.main.cts,webpack.config.main.js,webpack.config.main.mjs,webpack.config.main.mts,webpack.config.main.ts,webpack.config.mjs,webpack.config.mts,webpack.config.prod.babel.cjs,webpack.config.prod.babel.cts,webpack.config.prod.babel.js,webpack.config.prod.babel.mjs,webpack.config.prod.babel.mts,webpack.config.prod.babel.ts,webpack.config.prod.cjs,webpack.config.prod.cts,webpack.config.prod.js,webpack.config.prod.mjs,webpack.config.prod.mts,webpack.config.prod.ts,webpack.config.production.babel.cjs,webpack.config.production.babel.cts,webpack.config.production.babel.js,webpack.config.production.babel.mjs,webpack.config.production.babel.mts,webpack.config.production.babel.ts,webpack.config.production.cjs,webpack.config.production.cts,webpack.config.production.js,webpack.config.production.mjs,webpack.config.production.mts,webpack.config.production.ts,webpack.config.renderer.cjs,webpack.config.renderer.cts,webpack.config.renderer.js,webpack.config.renderer.mjs,webpack.config.renderer.mts,webpack.config.renderer.ts,webpack.config.server.cjs,webpack.config.server.cts,webpack.config.server.js,webpack.config.server.mjs,webpack.config.server.mts,webpack.config.server.ts,webpack.config.staging.babel.cjs,webpack.config.staging.babel.cts,webpack.config.staging.babel.js,webpack.config.staging.babel.mjs,webpack.config.staging.babel.mts,webpack.config.staging.babel.ts,webpack.config.staging.cjs,webpack.config.staging.cts,webpack.config.staging.js,webpack.config.staging.mjs,webpack.config.staging.mts,webpack.config.staging.ts,webpack.config.test.cjs,webpack.config.test.cts,webpack.config.test.js,webpack.config.test.mjs,webpack.config.test.mts,webpack.config.test.ts,webpack.config.ts,webpack.config.vendor.cjs,webpack.config.vendor.cts,webpack.config.vendor.js,webpack.config.vendor.mjs,webpack.config.vendor.mts,webpack.config.vendor.production.cjs,webpack.config.vendor.production.cts,webpack.config.vendor.production.js,webpack.config.vendor.production.mjs,webpack.config.vendor.production.mts,webpack.config.vendor.production.ts,webpack.config.vendor.ts,webpack.cts,webpack.dev.cjs,webpack.dev.cts,webpack.dev.js,webpack.dev.mjs,webpack.dev.mts,webpack.dev.ts,webpack.development.cjs,webpack.development.cts,webpack.development.js,webpack.development.mjs,webpack.development.mts,webpack.development.ts,webpack.dist.cjs,webpack.dist.cts,webpack.dist.js,webpack.dist.mjs,webpack.dist.mts,webpack.dist.ts,webpack.js,webpack.mix.cjs,webpack.mix.cts,webpack.mix.js,webpack.mix.mjs,webpack.mix.mts,webpack.mix.ts,webpack.mjs,webpack.mts,webpack.prod.cjs,webpack.prod.config.cjs,webpack.prod.config.cts,webpack.prod.config.js,webpack.prod.config.mjs,webpack.prod.config.mts,webpack.prod.config.ts,webpack.prod.cts,webpack.prod.js,webpack.prod.mjs,webpack.prod.mts,webpack.prod.ts,webpack.production.cjs,webpack.production.cts,webpack.production.js,webpack.production.mjs,webpack.production.mts,webpack.production.ts,webpack.server.cjs,webpack.server.cts,webpack.server.js,webpack.server.mjs,webpack.server.mts,webpack.server.ts,webpack.test.cjs,webpack.test.cts,webpack.test.js,webpack.test.mjs,webpack.test.mts,webpack.test.ts,webpack.ts,webpackfile.cjs,webpackfile.cts,webpackfile.js,webpackfile.mjs,webpackfile.mts,webpackfile.ts
xml:.htaccess
yarn:.yarn-integrity,.yarnclean,.yarnrc,.yarnrc.yaml,.yarnrc.yml,yarn-error.log,yarn.lock"""

    private const val EXTENSIONS = """android:apk,dex,smali
assembly:a51,aea,agc,ags,argus,asm,binsource,inc,mitigus,ms,nasm,s
audio:8svx,aa,aac,aax,ac3,aif,aiff,alac,amr,ape,caf,cda,cdr,dss,ec3,efs,enc,flac,flp,gsm,it,m3u,m3u8,m4a,m4b,m4p,m4r,mid,mka,mmf,mod,mp3,mpc,mscz,mtm,mui,musx,mxl,nsa,opus,pkf,qcp,ra,rf64,rip,sdt,sesx,sf2,stap,tg,voc,vqf,wav,weba,wfp,wma,wpl,wproj,wv
c:c,i,mi
certificate:cer,cert,crt
console:awk,bash,bash_aliases,bash_login,bash_logout,bash_profile,bashrc,bat,cmd,csh,cshrc,ebuild,eclass,exp,fish,ksh,nu,profile,sh,tcsh,tcshrc,xprofile,xsession,xsessionrc,xsh,yash_profile,yashrc,zlogin,zlogout,zprofile,zsh,zsh-theme,zshenv,zshrc
cpp:c++,c++m,cc,ccm,cp,cpp,cppm,cxx,cxxm,h.in,hpp.in,ii,ipp,ixx,mii,tpp,txx
csharp:cs,csharp,csx
css:css
dart:dart
database:accdb,accde,adp,bak,bdb,db,db3,dbf,dblite,dblite3,debugsymbols,dsql,fdb,feather,frm,gdb,ibd,kdbx,ldf,mdb,mde,mdf,myd,myi,ndf,odb,orc,parquet,pdb,pgsql,pkb,pks,plpgsql,postgres,psql,sdf,sql,sqlite,sqlite3,sqlnb
diff:diff,rej
docker:compose.yaml,compose.yml,containerfile,containerignore,docker-compose.yaml,docker-compose.yml,dockerfile,dockerignore
document:txt
elixir:eex,ex,exs,heex,leex
exe:exe,msi
font:bmap,eot,fnt,font,fonts,mrf,ntf,odttf,otf,sui,suit,ttc,ttf,woff,woff2
git:patch
go:go
gradle:gradle
graphql:gql,graphql
h:h
haskell:hs,lhs
html:asp,aspx,htm,html,html_vm,jshtm,rhtml,shtml,volt,xht,xhtml
image:3fr,afphoto,ami,apx,ari,arw,ase,aseprite,avif,bay,bmp,bpg,braw,brk,cap,clip,cpt,cr2,cr3,crw,cur,data,dcr,dcs,dds,dng,drf,eip,eps,erf,exr,fff,fpx,gbr,gif,gpr,heic,heif,icns,ico,iiq,img,jb2,jbig2,jfif,jng,jpeg,jpg,jxl,jxr,k25,kdc,kra,ktx,ktx2,mdc,mdp,mef,mos,mrw,nef,nrw,obm,ora,orf,pbm,pdn,pef,pgf,pgm,pic,png,pnm,ppm,ptx,pxn,r3d,raf,raw,reb,rw2,rwl,rwz,sai,sr2,srf,srw,tga,tif,tiff,webp,x3f,xcf
jar:jar
java:jav,java,jsp
javascript:cjs,es6,esx,js,mjs,pac
json:geojson,har,json,json5,jsonc,jsonl,jsonld,ndjson,ts.map,tsbuildinfo,webmanifest
jupyter:ipynb
key:asc,gpg,key,passwd,pem,pub,secret,sha256,sha256sum,sha256sums,shasum
kotlin:kt,kts
lock:lock
log:log
lua:lua
makefile:mk
markdown:copilotmd,litcoffee,markdn,markdown,md,mdown,mdtext,mdtxt,mdwn,mkd,mkdn,ronn,rst,workbook
nginx:nginx,nginxconf,nginxconfig
objective-c:m
pdf:pdf
perl:pm,pod,psgi,raku,t
php:ctp,php,php4,php5,phtml
postcss:pcss,sss
powerpoint:odp,potm,potx,ppa,ppam,pps,ppsm,ppsx,ppt,pptm,pptx
powershell:ps1,ps1xml,psc1,psd1,psm1,psrc,pssc
proto:proto
python:cpy,gyp,gypi,ipy,py,pyi,pyt,pyw,rpy
r:r,rhistory,rmd,rprofile,rt
react:jsx
react_ts:tsx
ruby:erb,gemspec,podspec,rake,rb,rbi,rbs,rbx,rjs,ru
rust:ron,rs
sass:sass,scss
scala:sc,scala
settings:cfg,cnf,conf,config,directory,dlc,ini,mak,npmrc,option,prefs,prop,properties,props,repo,settings,sln.dotsettings,sln.dotsettings.user,tool-versions
solidity:sol
svelte:svelte
svg:svg
swift:swift,swiftdeps,swiftdoc,swiftmodule,swiftsourceinfo,xcplayground
table:csv,ods,psv,tsv,xls,xlsm,xlsx
terraform:terraformignore,tf,tf.json,tfbackend,tfstate,tfvars
todo:todo
toml:toml,tosd
tsconfig:tsconfig.json
tune:env
typescript:cts,mts,ts
typescript-def:d.cts,d.ets,d.mts,d.ts
video:avi,flv,gifv,m2v,m4v,mkv,mov,mp2,mp4,mpe,mpeg,mpg,mpv,ogg,ogv,qt,rm,rmvb,vob,webm,wmv,yuv
vue:vue
word:doc,docx,odt,rtf
xml:ascx,atom,axaml,axml,bpmn,csl,csproj.user,dita,ditamap,dmn,dtd,dtml,ent,fxml,iml,isml,jmx,jrxml,launch,manifest,menu,opml,owl,plist,proj,project,publishsettings,pubxml,pubxml.user,rdf,resx,rng,rss,shproj,storyboard,targets,tld,tmlanguage,tmx,vbproj,vbproj.user,wsdl,wxi,wxl,wxs,xbl,xib,xliff,xml,xml.dist,xml.dist.sample,xmp,xoml,xpdl,xquery,xsd,xsl,xslt,xul
yaml:cff,eyaml,eyml,winget,yaml,yaml-tmlanguage,yaml-tmpreferences,yaml-tmtheme,yaml.dist,yml,yml.dist
zig:zig,zon
zip:001,7z,apfs,arj,br,brotli,bz2,bzip2,cab,cpio,deb,esd,far,fat,gz,gzip,hfs,lha,liz,lz,lz4,lz5,lzh,lzma,lzma2,ntfs,rar,rpm,squashfs,swm,tar,taz,tbz,tbz2,tgz,tlz,tpz,txz,tz,tzst,tzstd,wim,xar,xz,z,zip,zst,zstd"""
}
