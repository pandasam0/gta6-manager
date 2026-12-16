# رفيق ليونيدا (Leonida Companion)

License: GNU AGPL-3.0 (see LICENSE, includes OpenSSL linking exception as used by chiaki-ng).

Third-party components:
- chiaki-ng (https://github.com/streetpea/chiaki-ng), AGPL-3.0-only with OpenSSL exception. Fetched at build time (`scripts/fetch-chiaki.sh`, pinned tag), linked as `libchiaki`. Not vendored in this repository.
- Momiji / chiaki Android were used as architectural reference only. No code copied. The JNI bridge, decoder glue and UI in this folder are original.
- Google ML Kit Text Recognition and Translation (on-device).
- AndroidX, Kotlin, kotlinx-coroutines.

Source code offer (AGPL section 13): this repository is the complete corresponding source.
