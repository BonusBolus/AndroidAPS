package app.aaps.core.interfaces.aps

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class AutosensResult(

    //default values to show when autosens algorithm is not called
    var ratio: Double = 1.0,
    var carbsAbsorbed: Double = 0.0,
    var sensResult: String = "autosens not available",
    var pastSensitivity: String = "",
    var ratioLimit: String = "",
    // Dynamic sensitivity
    // insulin within last24h/average7days
    var ratioFromTdd: Double = 1.0,
    // carbs within last24h/average7days
    var ratioFromCarbs: Double = 1.0,

    // Display only, for the autosens detail dialog. Set by the oref1 sensitivity plugin, null from the
    // others. Nothing reads them back for dosing. BG values in mg/dL per 5 min.
    // All @Transient: the stored APS result is decoded strictly (APSResultExtension), so a new key would
    // make an older build fail to read the rows this build wrote.
    /** The median deviation of the last 8 h and 24 h. */
    @Transient var median8h: Double? = null,
    @Transient var median24h: Double? = null,
    /** The ratio of the last 8 h and 24 h, before the limits. */
    @Transient var ratio8h: Double? = null,
    @Transient var ratio24h: Double? = null,
    /** 8 or 24: the period whose ratio was used. */
    @Transient var hoursUsed: Int? = null,
    /** The ISF (mg/dL) and max daily basal (U/h) the ratios were computed with. */
    @Transient var sensUsed: Double? = null,
    @Transient var maxDailyBasal: Double? = null,
    /** How much of the ratio was used because of the amount of data, 0..1 (1 = full autosens). Set by `fillResult`. */
    @Transient var dataFactor: Double? = null,
    /**
     * The sorted deviations of the last 8 h and 24 h, padding zeros included. Local only: not stored and
     * not uploaded, up to 288 values each.
     */
    @Transient var deviations8h: DoubleArray? = null,
    @Transient var deviations24h: DoubleArray? = null
)
