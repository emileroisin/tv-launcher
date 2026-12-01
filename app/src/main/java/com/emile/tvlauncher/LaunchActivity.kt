package com.emile.tvlauncher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.emile.tvlauncher.data.Store
import java.text.Normalizer

/**
 * Relais invisible pour les raccourcis de la télécommande téléphone.
 * Le téléphone envoie un lien tvlauncher://open?name=Netflix (ou ?pkg=com.netflix.ninja) :
 * la TV ouvre cette activité, qui lance la bonne app puis disparaît.
 * Ça marche pour n'importe quelle app installée, sans connaître son nom de paquet à l'avance.
 */
class LaunchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        finish()
    }

    private fun handle(intent: Intent?) {
        val uri = intent?.data ?: return
        val name = uri.getQueryParameter("name")
        val pkg = uri.getQueryParameter("pkg")

        if (name.equals("launcher", ignoreCase = true)) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }

        val target = pkg?.takeIf { isLaunchable(it) } ?: name?.let { findByLabel(it) }
        if (target == null) {
            Toast.makeText(this, "App introuvable sur la TV : ${name ?: pkg}", Toast.LENGTH_SHORT).show()
            return
        }
        val launch = packageManager.getLeanbackLaunchIntentForPackage(target)
            ?: packageManager.getLaunchIntentForPackage(target)
            ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            startActivity(launch)
            val store = Store(this)
            store.recent = (listOf(target) + store.recent.filter { it != target }).take(10)
            store.markOpened(target)
        }
    }

    private fun isLaunchable(pkg: String) =
        packageManager.getLeanbackLaunchIntentForPackage(pkg) != null ||
            packageManager.getLaunchIntentForPackage(pkg) != null

    /** Cherche l'app par son nom affiché (sans tenir compte des majuscules, accents et espaces). */
    private fun findByLabel(name: String): String? {
        val wanted = normalize(name)
        if (wanted.isEmpty()) return null
        val pm = packageManager
        val candidates = (
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0) +
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            ).map { it.activityInfo.packageName to normalize(it.loadLabel(pm).toString()) }
            .filter { it.first != packageName }
        return (candidates.firstOrNull { it.second == wanted }
            ?: candidates.firstOrNull { it.second.startsWith(wanted) }
            ?: candidates.firstOrNull { it.second.contains(wanted) })?.first
    }

    private fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9+]"), "")
}
