// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.common

sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>

    data class Err(val error: Throwable, val message: String) : Outcome<Nothing>

    fun <R> map(transform: (T) -> R): Outcome<R> =
        when (this) {
            is Ok -> Ok(transform(value))
            is Err -> this
        }

    fun getOrNull(): T? =
        when (this) {
            is Ok -> value
            is Err -> null
        }
}
