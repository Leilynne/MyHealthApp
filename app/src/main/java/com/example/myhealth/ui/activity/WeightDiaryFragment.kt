package com.example.myhealth.ui.activity

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.myhealth.R
import com.example.myhealth.databinding.FragmentWeightDiaryBinding
import com.example.myhealth.databinding.ItemWeightDiaryBinding
import com.example.myhealth.models.WeightParameterResponse
import com.example.myhealth.network.ApiClient
import com.example.myhealth.time.ApiDateTime
import com.example.myhealth.ui.common.RecordDeletion
import com.example.myhealth.ui.export.DiaryExportControl
import com.example.myhealth.ui.paging.PagedCollection
import com.example.myhealth.ui.paging.PagingBar
import com.example.myhealth.validation.DecimalInput
import java.time.ZoneId

class WeightDiaryFragment : Fragment() {
    private val exportControl = DiaryExportControl(this, false)
    private val deletion = RecordDeletion(this)
    private var binding: FragmentWeightDiaryBinding? = null
    private var pages: PagedCollection<WeightParameterResponse>? = null
    private var viewingZone = ZoneId.systemDefault()
    private val rows = ArrayList<WeightParameterResponse>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val view = FragmentWeightDiaryBinding.inflate(inflater, container, false)
        binding = view
        val adapter = DiaryAdapter()
        view.weightDiaryRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        view.weightDiaryRecyclerView.adapter = adapter
        exportControl.attach(view.root, R.id.exportWeightPdf, state, ::loadDiary)
        val bar = PagingBar.below(view.weightDiaryRecyclerView)
        pages = PagedCollection("weight-parameters", WeightParameterResponse::class.java) { result ->
            rows.clear()
            rows.addAll(result.rows)
            adapter.notifyDataSetChanged()
            view.weightDiaryRecyclerView.scrollToPosition(0)
            bar.render(result)
        }
        bar.bind(pages)
        loadDiary()
        return view.root
    }

    private fun loadDiary() {
        viewingZone = exportControl.zone()
        pages?.reset(exportControl.filters())
    }

    private fun deleteMeasurement(item: WeightParameterResponse) {
        val label = ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", viewingZone) +
            " · " + DecimalInput.format(item.weight) + " кг"
        deletion.confirm(item.id, label,
            { ApiClient.getApiService().deleteWeightParameter(item.id) },
            { pages?.refresh() }, { binding?.weightDiaryRecyclerView?.adapter?.notifyDataSetChanged() })
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        exportControl.observe()
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        exportControl.save(state)
    }

    override fun onDestroyView() {
        pages?.cancel()
        pages = null
        deletion.cancel()
        exportControl.destroyView()
        binding = null
        super.onDestroyView()
    }

    private class RowHolder(val row: ItemWeightDiaryBinding) : RecyclerView.ViewHolder(row.root)

    private inner class DiaryAdapter : RecyclerView.Adapter<RowHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = RowHolder(
            ItemWeightDiaryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: RowHolder, position: Int) {
            val item = rows[position]
            with(holder.row) {
                deleteMeasurement.isEnabled = item.id > 0 && !deletion.pending(item.id)
                deleteMeasurement.contentDescription = getString(R.string.measurement_delete,
                    ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", viewingZone))
                deleteMeasurement.setOnClickListener { deleteMeasurement(item) }
                weightDiaryTime.text = ApiDateTime.format(item.datetime, "HH:mm", viewingZone)
                weightDiaryDate.text = ApiDateTime.format(item.datetime, "dd.MM.yyyy", viewingZone)
                weightDiaryValue.text = DecimalInput.format(item.weight)
            }
        }

        override fun getItemCount() = rows.size
    }
}
