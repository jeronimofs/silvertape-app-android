// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.fediverse

/**
 * Transport abstraction for fediverse servers (Mastodon REST API v1/v2 primary,
 * ActivityPub C2S optional stretch goal).
 */
interface FediverseBackend {
    val backendId: String
}
