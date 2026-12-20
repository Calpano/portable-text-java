package com.calpano.portabletext.xml;

/**
 * What {@link XmlReader} finds, in the order of the source, as SAX has it.
 *
 * <p>Each event says where it is: {@code from} and {@code to} are positions in the source, counted in {@code char}s as
 * {@link String} counts them. Together the events cover every character of the source once, in order, so that whoever
 * wants the source back gets it from them. Two exceptions, both marked: what an entity declared in the document stands
 * for, which is read where its reference is and has the reference's place; and {@link #problem}, which says something
 * about source that another event covers.
 *
 * <p>All methods do nothing, so a handler only writes those it needs.
 */
public interface XmlHandler {

    /** Before all others. */
    default void startDocument(String source) {}

    /** After all others. */
    default void endDocument() {}

    /**
     * {@code <?xml version="1.0" encoding="UTF-8"?>}, also anywhere else than at the start, where it is wrong.
     *
     * @param version null where it is not given, as {@code encoding} and {@code standalone}
     */
    default void declaration(int from, int to, String version, String encoding, String standalone) {}

    /**
     * {@code <!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://...">}. Entities declared in its internal subset are
     * then known to the reader.
     *
     * @param publicId null where it is not given, as {@code systemId} and {@code internalSubset}
     * @param internalSubset what is between {@code [} and {@code ]}, as written
     */
    default void doctype(int from, int to, String name, String publicId, String systemId, String internalSubset) {}

    /**
     * A start tag, or a tag that is an empty element: then {@link #endElement} follows at once.
     *
     * @param tag only for the time of the call: the reader writes the next tag into it
     */
    default void startElement(XmlTag tag) {}

    /**
     * The end of an element.
     *
     * @param from where its end tag starts; equal to {@code to} where the source has no end tag for it, as for
     *     {@code <a/>}, or where the end tag is missing
     * @param name the name of the element that ends, which is that of its start tag
     */
    default void endElement(int from, int to, String name) {}

    /**
     * Text between tags, with its references to characters and entities replaced and its line ends as {@code \n}.
     * Spaces and line ends between elements are text as well: whether they count, the receiver decides.
     */
    default void text(int from, int to, String text) {}

    /** {@code <![CDATA[...]]>}: text as it is written. */
    default void cdata(int from, int to, String text) {}

    /** {@code <!--...-->}, without these. */
    default void comment(int from, int to, String text) {}

    /** {@code <?target data?>}, which is not the declaration. */
    default void instruction(int from, int to, String target, String data) {}

    /**
     * Source that the reader cannot read, as it is: a tag that does not end, an end tag that closes nothing, a comment
     * without its end. Nothing that the source has is lost.
     *
     * @param why in a few words
     */
    default void raw(int from, int to, String source, String why) {}

    /**
     * Something that is not as XML has it, where the reader still knew what was meant: a value without quotes, a name
     * that no namespace is declared for, a reference to an entity that is not declared. Says something about source
     * that other events cover.
     */
    default void problem(int from, int to, String message) {}
}
