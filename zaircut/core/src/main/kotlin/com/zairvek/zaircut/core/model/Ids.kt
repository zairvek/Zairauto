package com.zairvek.zaircut.core.model

import java.util.UUID

object Ids {
    fun new(prefix: String): String = prefix + "_" + UUID.randomUUID().toString().replace("-", "").take(12)
}
