package com.jayjeyaruban.brew.ui.preview

import com.jayjeyaruban.brew.domain.Mass
import com.jayjeyaruban.brew.domain.bean.BeanId
import com.jayjeyaruban.brew.domain.bean.BeanSchema
import com.jayjeyaruban.brew.domain.brew.Impression
import com.jayjeyaruban.brew.domain.brew.RecentBrew
import com.jayjeyaruban.brew.domain.recipe.EspressoMachineId
import com.jayjeyaruban.brew.domain.recipe.EspressoMachineSchema
import com.jayjeyaruban.brew.domain.recipe.GrinderId
import com.jayjeyaruban.brew.domain.recipe.GrinderSchema
import com.jayjeyaruban.brew.domain.recipe.RecipeId
import com.jayjeyaruban.brew.domain.recipe.RecipeSchema
import kotlin.time.Duration.Companion.seconds

object PreviewData {
    val recipes = listOf(
        RecipeSchema.Data(
            RecipeId(1),
            BeanSchema.Data(BeanId(10), "Ethiopia Guji"),
            GrinderSchema.Data(GrinderId(21), "Niche Zero"),
            EspressoMachineSchema.Data(EspressoMachineId(31), "Lelit Mara X"),
            Mass(18),
            Mass(36),
        ),
        RecipeSchema.Data(
            RecipeId(2),
            BeanSchema.Data(BeanId(11), "Colombia Huila"),
            GrinderSchema.Data(GrinderId(22), "DF64 Gen 2"),
            EspressoMachineSchema.Data(EspressoMachineId(32), "Rancilio Silvia"),
            Mass(19),
            Mass(38),
        ),
    )

    val recentBrews = listOf(
        RecentBrew(
            recipeId = RecipeId(1),
            beanName = "Ethiopia Guji",
            dose = Mass(18),
            output = Mass(36),
            brewTime = 30.seconds,
            impression = Impression.Positive,
        ),
        RecentBrew(
            recipeId = RecipeId(2),
            beanName = "Colombia Huila",
            dose = Mass(19),
            output = Mass(39),
            brewTime = 31.seconds,
            impression = Impression.Neutral,
        ),
    )
}
