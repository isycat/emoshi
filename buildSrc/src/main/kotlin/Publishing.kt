import org.gradle.api.Project
import org.gradle.api.credentials.HttpHeaderCredentials
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.authentication.http.HttpHeaderAuthentication
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.credentials
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType

/** Publishes a library to repo.isycat.com, or to its private part, with the token in ISYCAT_REPO_MASTER_TOKEN. */
fun Project.publishToIsycat(title: String, about: String) {
    apply(plugin = "maven-publish")
    val token = providers.environmentVariable("ISYCAT_REPO_MASTER_TOKEN")
    extensions.getByType<PublishingExtension>().apply {
        for ((id, address) in listOf("Isycat" to "https://repo.isycat.com", "IsycatPrivate" to "https://repo.isycat.com/private")) {
            repositories.maven {
                name = id
                url = uri(address)
                credentials(HttpHeaderCredentials::class) {
                    name = "Authorization"
                    value = "Bearer " + token.getOrElse("")
                }
                authentication { create<HttpHeaderAuthentication>("header") }
            }
        }
        publications.withType<MavenPublication>().configureEach {
            pom {
                name.set(title)
                description.set(about)
                url.set("https://github.com/isycat/emoshi")
                developers { developer { id.set("isycat") } }
                scm { url.set("https://github.com/isycat/emoshi") }
            }
        }
    }
}
