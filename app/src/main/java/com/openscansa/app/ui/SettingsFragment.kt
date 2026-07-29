package com.openscansa.app.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.openscansa.app.databinding.FragmentSettingsBinding
import com.openscansa.app.viewmodel.SettingsViewModel

class SettingsFragment : Fragment() {
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val viewModel: SettingsViewModel by activityViewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel.torchEnabled.observe(viewLifecycleOwner) { enabled ->
            if (binding.torchSwitch.isChecked != enabled) binding.torchSwitch.isChecked = enabled
        }
        binding.torchSwitch.setOnCheckedChangeListener { _, checked -> viewModel.setTorchEnabled(checked) }
    }

    override fun onDestroyView() { _binding = null; super.onDestroyView() }
}
