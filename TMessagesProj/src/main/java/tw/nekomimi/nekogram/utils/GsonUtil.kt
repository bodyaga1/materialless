package tw.nekomimi.nekogram.utils

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.Strictness
import java.io.Reader

object GsonUtil {

    private val gson = GsonBuilder()
        .setStrictness(Strictness.LENIENT)
        .create()

    @JvmStatic
    fun toJsonObject(json: String): JsonObject {
        return gson.fromJson(json, JsonObject::class.java)
    }

    /** Parse a stream with the same lenient settings and full-consumption check. */
    @JvmStatic
    fun readJsonObject(reader: Reader): JsonObject? {
        return gson.fromJson(reader, JsonObject::class.java)
    }

}
