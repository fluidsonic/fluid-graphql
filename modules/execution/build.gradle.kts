import io.fluidsonic.gradle.fluidLibraryModule

fluidLibraryModule(description = "GraphQL query execution engine with validation") {
	targets {
		common {
			dependencies {
				api(project(":fluid-graphql-language"))

				implementation(kotlinx("coroutines-core", "1.10.2"))

				// Execution needs dsl for exactly one thing: to *extend* it. `sources/dsl/GDslForExecution.kt` adds
				// the resolver and coercer surface that the dsl module deliberately does not know about, as
				// extensions on `GSchemaBuilder`'s nested builder interfaces. It is the only file in this module
				// that names a dsl type — everything else (GExecutor, the resolvers, the coercers, the converters,
				// validation) works on `GSchema` and the AST alone.
				//
				// Keep this `implementation`, never `api`. Execution must stay usable — and dsl must stay absent
				// from a consumer's compile classpath — for the case that motivates this module: parse, validate
				// and execute a schema that was not written with the Kotlin DSL. Promoting it to `api` would put
				// dsl in front of every such consumer and make the bridge part of what depending on execution
				// promises, which is the opposite of the layering (language <- dsl <- execution, one direction
				// only: dsl must never need execution).
				//
				// The constraint this places on new code: no public declaration outside `sources/dsl/` may take,
				// return or inherit from a dsl type. The bridge itself unavoidably does, and gets away with it
				// because it is unreachable without writing the DSL — so its caller already depends on dsl
				// directly, or on the umbrella `fluid-graphql` artifact, which `api`-depends on both modules.
				implementation(project(":fluid-graphql-dsl"))
			}

			testDependencies {
				implementation(kotlinx("coroutines-test", "1.10.2"))
			}
		}

		jvm()
	}
}
