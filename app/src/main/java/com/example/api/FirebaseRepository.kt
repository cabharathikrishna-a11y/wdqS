package com.example.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object FirebaseRepository {
    private val _usersState = MutableStateFlow<Map<String, UserRemote>>(emptyMap())
    val usersState: StateFlow<Map<String, UserRemote>> = _usersState.asStateFlow()

    fun updateUsers(newUsers: Map<String, UserRemote>) {
        _usersState.update { currentMap ->
            val mutableMap = currentMap.toMutableMap()
            newUsers.forEach { (username, user) ->
                mutableMap[username] = user.copy(
                    todaysFocusRecords = user.todaysFocusRecords?.toList() ?: emptyList()
                )
            }
            mutableMap
        }
    }

    fun setUsers(newUsers: Map<String, UserRemote>) {
        _usersState.update { newUsers }
    }

    fun getUsers(): Map<String, UserRemote> {
        return _usersState.value
    }
}
