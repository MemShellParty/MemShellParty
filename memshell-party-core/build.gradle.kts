plugins {
    alias(libs.plugins.lombok)
    id("java8-library-conventions")
}

description = "MemShellParty generation engine"

dependencies {
    api(project(":memshell-party-api"))
    api(libs.jackson.annotations)
    implementation(libs.classobf) {
        // NOTE: class-obf is GPL-3.0 while this repository is MIT. Publishing this module to
        // Maven Central distributes a combined work; resolve licensing (isolate/replace/relicense)
        // before the next release.
        exclude(group = "org.yaml", module = "snakeyaml")
        exclude(group = "com.beust", module = "jcommander")
        // class-obf 传递 ASM 9.7.1，而 ClassRenameUtils 用的 Remapper(int) 到 9.9 才加入；
        // 排除后统一由下面的 asm-commons（版本仍由 libs.versions.toml 管理）提供。
        exclude(group = "org.ow2.asm")
    }
    // 显式声明并随 POM 发布，让下游 Maven 以 depth-2 依赖稳定选中 9.10.1；
    // 否则 class-obf 传递的 9.7.1 会因就近仲裁胜出，Jakarta 归一化抛 NoSuchMethodError。
    implementation(libs.asm.commons)
    testImplementation(libs.junit.jupiter)
    // 自定义内存马归一化测试：生成期只提供 javax API，用来证明 jakarta 输入不依赖 jakarta jar
    testImplementation(libs.javax.servlet.api)
    testImplementation(libs.hamcrest)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    // class-obf 的相对路径临时文件已由 ClassObfuscation 重定向到每次调用的独立临时目录，
    // 不依赖 CWD，也无需按 test worker 隔离工作目录。
}
