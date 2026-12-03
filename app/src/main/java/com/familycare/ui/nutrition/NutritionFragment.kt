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
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val layoutRes = if (isMemberRole()) {
            R.layout.fragment_member_meal
        } else {
            R.layout.fragment_nutrition_menu
        }
        return inflater.inflate(layoutRes, container, false)
    }

    private fun isMemberRole(): Boolean {
        val context = requireContext()
        val role = requireActivity().intent.getStringExtra(HomeActivity.EXTRA_USER_ROLE)
            ?: context.getSharedPreferences(HomeActivity.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(HomeActivity.KEY_USER_ROLE, HomeActivity.ROLE_PARENT)
        return role == HomeActivity.ROLE_MEMBER
    }
}
