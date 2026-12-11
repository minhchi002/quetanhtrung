package vn.edu.quetanhtrung.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore

class PhotoRepository(private val context: Context) {

    fun loadPhotos(): List<PhotoItem> {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )

        val selection = "${MediaStore.Images.Media.SIZE} > 0"
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        return buildList {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val pathColumn = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val widthColumn = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightColumn = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    add(
                        PhotoItem(
                            id = id,
                            uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                            path = if (pathColumn >= 0) cursor.getString(pathColumn) ?: "" else "",
                            size = cursor.getLong(sizeColumn),
                            dateModified = cursor.getLong(dateColumn),
                            width = if (widthColumn >= 0) cursor.getInt(widthColumn) else 0,
                            height = if (heightColumn >= 0) cursor.getInt(heightColumn) else 0
                        )
                    )
                }
            }
        }
    }
}
