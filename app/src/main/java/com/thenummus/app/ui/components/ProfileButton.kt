package com.thenummus.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.data.sync.ProfilePhoto
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class ProfilePhotoViewModel @Inject constructor(photo: ProfilePhoto) : ViewModel() {
    val photo: StateFlow<Bitmap?> = photo.photo
}

/** Opens Settings. Shows the Google account photo once there is one, otherwise the profile icon. */
@Composable
fun ProfileButton(onClick: () -> Unit, viewModel: ProfilePhotoViewModel = hiltViewModel()) {
    val photo by viewModel.photo.collectAsStateWithLifecycle()
    val bitmap = photo
    if (bitmap == null) {
        IconAction(NummusIcons.Profile, "Settings", onClick, tint = Color.White, background = Color.White.copy(alpha = 0.14f))
        return
    }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Image(
        image,
        contentDescription = "Settings",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clickable(onClickLabel = "Settings", role = Role.Button, onClick = onClick),
    )
}

/** The Google account photo in a circle of [size], or [fallback] while there is none. */
@Composable
fun ProfileAvatar(size: Dp, viewModel: ProfilePhotoViewModel = hiltViewModel(), fallback: @Composable () -> Unit) {
    val photo by viewModel.photo.collectAsStateWithLifecycle()
    val bitmap = photo ?: return fallback()
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
}

/** A tab's title with the profile button on the right. */
@Composable
fun TabTitle(title: String, onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = NummusType.screenTitle, color = Color.White, modifier = Modifier.weight(1f))
        ProfileButton(onOpenSettings)
    }
}
