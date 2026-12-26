plugins {
    alias(libs.plugins.onvo.feature)
}

compose.resources {
    packageOfResClass = "me.onvo.feature.auth.resources"
    generateResClass = always
}
