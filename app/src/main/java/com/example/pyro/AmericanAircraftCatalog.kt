package com.example.pyro

/** Historical era driving cruise speed, wingspan feel, and procedural engine audio/haptics. */
enum class AircraftEra {
  WWI_BIPLANE,
  WWII_PISTON,
  COLD_WAR_JET,
  MODERN_STEALTH,
  HELICOPTER,
}

/** Iconic American aircraft & helicopter roster spanning WWI (1917) to present day. */
enum class AircraftType {
  CURTISS_JN4_JENNY,
  THOMAS_MORSE_S4_SCOUT,
  P51D_MUSTANG,
  P38_LIGHTNING,
  F4U_CORSAIR,
  B17_FLYING_FORTRESS,
  F86_SABRE,
  F4_PHANTOM_II,
  SR71_BLACKBIRD,
  F14_TOMCAT,
  F16_FIGHTING_FALCON,
  F22_RAPTOR,
  B2_SPIRIT,
  F35_LIGHTNING_II,
  UH1_HUEY,
  AH64_APACHE,
  CH47_CHINOOK,
  UH60_BLACK_HAWK,
}

/** Lightweight aircraft identity & flight envelope. All 3D geometry, engines, and rotors live in [Aircraft3DCatalog]. */
data class AircraftSpec(
  val type: AircraftType,
  val era: AircraftEra,
  val wingspanDp: Float,
  val baseSpeedDp: Float,
)

/** Roster of 18 iconic American aircraft and helicopters spanning WWI to present day. */
object AmericanAircraftCatalog {
  val all: List<AircraftSpec> =
    listOf(
      // WWI Era (1917–1918)
      AircraftSpec(AircraftType.CURTISS_JN4_JENNY, AircraftEra.WWI_BIPLANE, 58f, 155f),
      AircraftSpec(AircraftType.THOMAS_MORSE_S4_SCOUT, AircraftEra.WWI_BIPLANE, 50f, 170f),
      // WWII Era (1941–1945)
      AircraftSpec(AircraftType.P51D_MUSTANG, AircraftEra.WWII_PISTON, 56f, 250f),
      AircraftSpec(AircraftType.P38_LIGHTNING, AircraftEra.WWII_PISTON, 64f, 255f),
      AircraftSpec(AircraftType.F4U_CORSAIR, AircraftEra.WWII_PISTON, 58f, 248f),
      AircraftSpec(AircraftType.B17_FLYING_FORTRESS, AircraftEra.WWII_PISTON, 76f, 195f),
      // Cold War Jet Era
      AircraftSpec(AircraftType.F86_SABRE, AircraftEra.COLD_WAR_JET, 54f, 325f),
      AircraftSpec(AircraftType.F4_PHANTOM_II, AircraftEra.COLD_WAR_JET, 60f, 355f),
      AircraftSpec(AircraftType.SR71_BLACKBIRD, AircraftEra.COLD_WAR_JET, 68f, 425f),
      // Modern & Stealth Era
      AircraftSpec(AircraftType.F14_TOMCAT, AircraftEra.MODERN_STEALTH, 62f, 370f),
      AircraftSpec(AircraftType.F16_FIGHTING_FALCON, AircraftEra.MODERN_STEALTH, 54f, 375f),
      AircraftSpec(AircraftType.F22_RAPTOR, AircraftEra.MODERN_STEALTH, 62f, 390f),
      AircraftSpec(AircraftType.B2_SPIRIT, AircraftEra.MODERN_STEALTH, 78f, 285f),
      AircraftSpec(AircraftType.F35_LIGHTNING_II, AircraftEra.MODERN_STEALTH, 56f, 380f),
      // Helicopters
      AircraftSpec(AircraftType.UH1_HUEY, AircraftEra.HELICOPTER, 60f, 148f),
      AircraftSpec(AircraftType.AH64_APACHE, AircraftEra.HELICOPTER, 62f, 172f),
      AircraftSpec(AircraftType.UH60_BLACK_HAWK, AircraftEra.HELICOPTER, 64f, 166f),
      AircraftSpec(AircraftType.CH47_CHINOOK, AircraftEra.HELICOPTER, 70f, 158f),
    )
}
