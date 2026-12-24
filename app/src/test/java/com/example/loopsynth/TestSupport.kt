package com.example.loopsynth

import com.example.loopsynth.data.LoopRepository
import com.example.loopsynth.data.TextStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Speicher ohne Android. */
class MemoryStore(vararg initial: Pair<String, String>) : TextStore {
    val texts = mutableMapOf(*initial)
    override fun all(): Map<String, String> = texts.toMap()
    override fun write(changes: Map<String, String?>) =
        changes.forEach { (key, value) -> if (value == null) texts -= key else texts[key] = value }
}

/** Ersetzt den Main-Thread, damit ViewModels in Unit-Tests laufen. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

fun viewModel(store: TextStore = MemoryStore()) = LoopViewModel(LoopRepository(store))
