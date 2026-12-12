package com.manoj.swipegallery.data

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.manoj.swipegallery.data.model.PermissionAccessState

/**
 * Handles modern Android photo permission checks across API 24–36,
 * including Android 14+ Selected Photos Access (READ_MEDIA_VISUAL_USER_SELECTED).
 */
object PhotoPermissionHelper {

    fun requiresLegacyWriteStoragePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    fun hasLegacyWriteStoragePermission(context: Context): Boolean {
        if (!requiresLegacyWriteStoragePermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE
        )
        else -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
    }

    fun primaryPermission(): String = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> Manifest.permission.READ_MEDIA_IMAGES
        else -> Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun evaluateState(
        context: Context,
        activity: Activity?,
        hasRequestedOnce: Boolean
    ): PermissionAccessState {
        val hasPrimaryRead = ContextCompat.checkSelfPermission(
            context,
            primaryPermission()
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPrimaryRead && hasLegacyWriteStoragePermission(context)) {
            return PermissionAccessState.GrantedFull
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasPartialAccess = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPartialAccess) {
                return PermissionAccessState.GrantedPartial
            }
        }

        if (!hasRequestedOnce) {
            return PermissionAccessState.NotRequested
        }

        val shouldShowRationale = activity != null &&
            requiredPermissions().any { permission ->
                ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
            }

        return if (shouldShowRationale) {
            PermissionAccessState.Denied
        } else {
            PermissionAccessState.PermanentlyDenied
        }
    }
}
