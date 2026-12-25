package com.example.ui.screens.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.DocumentSnippetDao
import com.example.data.database.ProjectDao
import com.example.data.database.ProjectEntity
import com.example.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val projectDao: ProjectDao,
    private val snippetDao: DocumentSnippetDao,
    private val appContext: Context
) : ViewModel() {
    val projects: StateFlow<List<ProjectEntity>> = projectDao.getAllProjects()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            snippetDao.deleteSnippetsForProject(project.id)
            projectDao.deleteProject(project)
            FileUtils.deleteProjectFiles(
                context = appContext,
                projectId = project.id,
                projectTitle = project.title,
                lastUpdated = project.lastUpdated
            )
        }
    }
}
