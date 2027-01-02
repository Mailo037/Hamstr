package javax.xml.parsers

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList

class DocumentBuilderFactory {
    var isNamespaceAware = false
    var isExpandEntityReferences = true
    fun setFeature(name: String, value: Boolean) {}
    fun newDocumentBuilder() = DocumentBuilder()
    companion object {
        fun newInstance() = DocumentBuilderFactory()
    }
}

class DocumentBuilder {
    fun parse(input: java.io.InputStream): Document = XmlDocument(input.readBytes().decodeToString())
}

private class XmlDocument(val xml: String) : Document {
    override fun getElementsByTagName(name: String) = tags(xml, name)
    override val documentElement: Element = XmlElement("root", xml)
}

private class XmlElement(val name: String, val xml: String) : Element {
    override val textContent: String? = Regex(">([\\s\\S]*?)<").find(xml)?.groupValues?.get(1) ?: xml
    override val childNodes: NodeList = tags(xml, "*")
    override val parentNode: Node? = null
    override fun getElementsByTagName(name: String) = tags(xml, name)
    override fun getAttribute(name: String) = Regex("""$name="([^"]*)"""").find(xml)?.groupValues?.get(1) ?: ""
}

private class XmlNodeList(private val nodes: List<Node>) : NodeList {
    override val length get() = nodes.size
    override fun item(index: Int) = nodes.getOrNull(index)
}

private fun tags(xml: String, name: String): NodeList {
    val pattern = if (name == "*") Regex("<([A-Za-z0-9:_-]+)[^>]*>([\\s\\S]*?)</\\1>") else Regex("<$name[^>]*>([\\s\\S]*?)</$name>")
    return XmlNodeList(pattern.findAll(xml).map { XmlElement(name, it.value) }.toList())
}
