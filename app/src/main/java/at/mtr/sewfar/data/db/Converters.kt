package at.mtr.sewfar.data.db

import androidx.room.TypeConverter
import at.mtr.sewfar.domain.FabricMaterial
import at.mtr.sewfar.domain.FabricType
import at.mtr.sewfar.domain.enumOrNull
import java.time.LocalDate

/** Dates without time are stored as ISO `yyyy-MM-dd` text (SPEC 8). Enums use Room's built-in name mapping. */
class Converters {
    @TypeConverter fun dateToText(date: LocalDate?): String? = date?.toString()
    @TypeConverter fun textToDate(text: String?): LocalDate? = text?.let(LocalDate::parse)

    // Unlike Room's own mapping, a name this app doesn't know (a damaged or edited backup) reads as none, not as a crash.
    @TypeConverter fun fabricTypeToText(type: FabricType?): String? = type?.name
    @TypeConverter fun textToFabricType(text: String?): FabricType? = text?.let { enumOrNull<FabricType>(it) }
    @TypeConverter fun fabricMaterialToText(material: FabricMaterial?): String? = material?.name
    @TypeConverter fun textToFabricMaterial(text: String?): FabricMaterial? = text?.let { enumOrNull<FabricMaterial>(it) }
}
