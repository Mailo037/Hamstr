package org.w3c.dom

interface Node {
    val textContent: String?
    val childNodes: NodeList
    val parentNode: Node?
}

interface Element : Node {
    fun getElementsByTagName(name: String): NodeList
    fun getAttribute(name: String): String
}

interface NodeList {
    val length: Int
    fun item(index: Int): Node?
}

interface Document {
    fun getElementsByTagName(name: String): NodeList
    val documentElement: Element
}
