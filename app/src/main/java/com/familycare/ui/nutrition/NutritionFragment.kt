
package com.familycare.ui.nutrition

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.familycare.HomeActivity
import com.familycare.R

class NutritionFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        val role = requireActivity().intent
            .getStringExtra(HomeActivity.EXTRA_USER_ROLE)
            ?: requireContext().getSharedPreferences(
                HomeActivity.PREFS_NAME,
                Context.MODE_PRIVATE
            ).getString(
                HomeActivity.KEY_USER_ROLE,
                HomeActivity.ROLE_PARENT
            )

        val layoutRes = when (role) {
            HomeActivity.ROLE_MEMBER -> R.layout.fragment_member_meal
            HomeActivity.ROLE_PARENT -> R.layout.fragment_nutrition_menu
            else -> R.layout.fragment_nutrition_menu
        }

        return inflater.inflate(layoutRes, container, false)
    }
}
