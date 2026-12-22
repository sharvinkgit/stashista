package com.stashista.core.ui

import com.stashista.core.designsystem.StashistaIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class FolderIconTest {
    private val groups = listOf(
        StashistaIcons.Food to "Pasta Recipes",
        StashistaIcons.Cup to "Coffee",
        StashistaIcons.Plane to "Goa trip",
        StashistaIcons.Music to "Playlist",
        StashistaIcons.Shirt to "Kapde",
        StashistaIcons.Flower to "Skincare",
        StashistaIcons.Dumbbell to "Gym",
        StashistaIcons.Code to "Coding",
        StashistaIcons.Book to "Novel",
        StashistaIcons.Home to "Garden ideas",
        StashistaIcons.Paw to "Dogs",
        StashistaIcons.Newspaper to "Blog",
        StashistaIcons.Palette to "Drawing",
        StashistaIcons.Film to "Anime",
        StashistaIcons.Graduation to "Exam",
        StashistaIcons.Person to "Baby stuff",
        StashistaIcons.Gift to "Birthday",
        StashistaIcons.Coin to "Budget",
        StashistaIcons.Controller to "Gaming",
        StashistaIcons.Smile to "Memes",
        StashistaIcons.Heart to "Love",
        StashistaIcons.Briefcase to "Career",
    )

    @Test
    fun eachGroupGetsItsIconOnce() {
        assertEquals(22, groups.map { it.first }.distinct().size)
        for ((icon, name) in groups) assertSame(name, icon, folderIcon(name))
    }

    @Test
    fun aNameWithNoKnownWordGetsTheFolder() {
        assertSame(StashistaIcons.Folder, folderIcon("Zzz"))
        assertSame(StashistaIcons.Folder, folderIcon(""))
    }

    @Test
    fun wordsMustBeWholeWords() {
        assertSame(StashistaIcons.Folder, folderIcon("Cookbook"))
        assertSame(StashistaIcons.Folder, folderIcon("Dogma"))
        assertSame(StashistaIcons.Folder, folderIcon("Bookmarks"))
        assertSame(StashistaIcons.Folder, folderIcon("Gymnasium"))
    }

    @Test
    fun caseIsIgnoredAndHindiAndMarathiWordsWork() {
        assertSame(StashistaIcons.Food, folderIcon("KHANA"))
        assertSame(StashistaIcons.Shirt, folderIcon("kapde"))
        assertSame(StashistaIcons.Home, folderIcon("Ghar ka khana"))
    }
}
