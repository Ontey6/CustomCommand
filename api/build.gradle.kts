plugins {
	 id("java")
}

repositories {
	 mavenCentral()
}

dependencies {
	 // GraalJS
	 compileOnly("org.graalvm.js:js-language:25.0.3")
	 compileOnly("org.graalvm.sdk:graal-sdk:25.0.3")

	 // lombok
	 compileOnly("org.projectlombok:lombok:1.18.42")
	 annotationProcessor("org.projectlombok:lombok:1.18.42")

	 // bStats base
	 implementation("org.bstats:bstats-base:3.2.1")

	 // ccmd-toast
	 implementation("fyi.pauli:api:1.1.6")

	 // updater-api
	 compileOnly("dev.paperstream:updater-api:1.10.0")

	 // JetBrains annotations
	 compileOnly("org.jetbrains:annotations:26.1.0")
}
