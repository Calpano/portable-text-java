package com.calpano.portabletext.highlight;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Which class of Pygments and Rouge a TextMate scope is. */
public final class Scopes {

    /** Of two that match, the longer one counts. An empty class ends the search: what is in there is plain. */
    private static final Map<String, String> KINDS = new LinkedHashMap<>();

    /** A scope and its class in each line; {@code $} for an empty class. {@code scopes.mjs} has the same. */
    static final String TABLE = """
                comment c
                comment.line c1
                comment.block cm
                comment.block.documentation cd
                comment.block.javadoc cd
                constant.language kc
                constant.numeric mi
                constant.numeric.decimal mi
                constant.numeric.float mf
                constant.numeric.hex mh
                constant.numeric.binary mb
                constant.numeric.octal mo
                constant.numeric.date ld
                constant.numeric.timestamp ld
                constant.dec.numeric mf
                constant.hex.numeric mh
                constant.character.escape se
                constant.character ni
                constant.other no
                constant.other.color mh
                constant.other.symbol ss
                constant.regexp sr
                constant.other.character-class.regexp sr
                entity.name.function nf
                entity.name.command nb
                entity.name.type nc
                entity.name.class nc
                entity.name.namespace nn
                entity.name.package nn
                entity.name.scope-resolution nn
                entity.name.section gh
                entity.name.tag nt
                entity.name.tag.yaml na
                entity.name.tag.http na
                entity.name.label nl
                entity.name.selector nt
                entity.other.attribute-name na
                entity.other.attribute-name.class.css nc
                entity.other.attribute-name.id.css nf
                entity.other.attribute-name.pseudo-class.css nd
                entity.other.attribute-name.pseudo-element.css nd
                entity.other.inherited-class nc
                invalid err
                invalid.deprecated n
                keyword k
                keyword.control.directive cp
                keyword.operator o
                keyword.operator.documentation.powershell cs
                keyword.operator.expression ow
                keyword.operator.new k
                keyword.operator.instanceof k
                keyword.operator.word ow
                keyword.operator.logical.python ow
                keyword.other.unit mi
                keyword.other.definition.ini na
                keyword.other.package kn
                keyword.other.import kn
                keyword.control.import kn
                keyword.control.from kn
                keyword.control.export kn
                keyword.codetag c
                markup.heading gh
                markup.bold gs
                markup.italic ge
                markup.inserted gi
                markup.deleted gd
                markup.changed go
                markup.inline.raw sb
                markup.fenced_code.block $
                markup.underline.link sx
                meta.diff.header gh
                meta.diff.range gu
                meta.diff.index gh
                meta.embedded $
                meta.interpolation $
                meta.template.expression $
                meta.preprocessor cp
                meta.separator.diff gh
                meta.tag.sgml cp
                meta.tag.metadata.doctype cp
                meta.tag.preprocessor cp
                meta.decorator nd
                punctuation.bracket p
                punctuation.accessor o
                punctuation.definition.annotation nd
                punctuation.definition.block p
                punctuation.definition.decorator nd
                punctuation.definition.dictionary p
                punctuation.definition.array p
                punctuation.definition.parameters p
                punctuation.definition.arguments p
                punctuation.definition.subshell p
                punctuation.definition.list p
                punctuation.definition.block.sequence p
                punctuation.definition.mapping p
                punctuation.definition.sequence p
                punctuation.definition.tag nt
                punctuation.definition.group p
                punctuation.definition.template-expression si
                punctuation.definition.variable nv
                punctuation.definition.map p
                punctuation.delimiter p
                punctuation.section p
                punctuation.section.embedded si
                punctuation.separator p
                punctuation.separator.key-value.html o
                punctuation.separator.key-value.xml o
                punctuation.separator.key-value.ini o
                punctuation.separator.namespace.xml nt
                punctuation.section.embedded.begin.php cp
                punctuation.terminator p
                storage k
                storage.modifier kd
                storage.modifier.import nn
                storage.modifier.package nn
                storage.type kd
                storage.type.generic nc
                storage.type.java nc
                storage.type.object.array nc
                storage.type.primitive kt
                storage.type.built-in kt
                storage.type.annotation nd
                storage.type.sql kt
                storage.type.numeric kt
                storage.type.string.python sa
                string s
                string.interpolated sb
                string.other.link sx
                string.quoted.double s2
                string.quoted.single s1
                string.quoted.triple sh
                string.quoted.docstring sd
                string.interpolated.makefile nv
                string.quoted.other.lt-gt.include cpf
                string.regexp sr
                string.template sb
                string.unquoted.plain s
                string.unquoted.argument $
                string.unquoted.heredoc sh
                string.unquoted.cdata cp
                support.class nc
                support.constant no
                support.constant.property-value kc
                support.constant.color no
                support.constant.font-name no
                support.function nf
                support.function.builtin nb
                support.function.magic fm
                support.type nc
                support.type.property-name na
                support.type.property-name.css nl
                support.type.property-name.json nl
                support.type.builtin kt
                support.type.primitive kt
                support.variable nb
                variable.language vc
                variable.language.this k
                variable.language.super k
                variable.language.self bp
                variable.other.normal nv
                variable.other.bracket nv
                variable.other.assignment nv
                variable.other.positional nv
                variable.other.special nv
                variable.other.readwrite.instance vi
                variable.other.readwrite.global vg
                variable.other.readwrite.class vc
                variable.other.constant no
                variable.other.php nv
                variable.other.powershell nv
                variable.other.readwrite.powershell nv
                variable.other.makefile nv
                variable.css nv
                variable.scss nv
                variable.parameter.handlebars nv
                """;

    static {
        for (int at = 0; at < TABLE.length(); ) {
            int space = TABLE.indexOf(' ', at);
            int end = TABLE.indexOf('\n', at);
            KINDS.put(TABLE.substring(at, space), TABLE.substring(space + 1, end).replace("$", ""));
            at = end + 1;
        }
    }

    private Scopes() {}

    /**
     * @param scopes from the outside to the inside, as TextMate has them
     * @return {@code null} for nothing in particular
     */
    public static String kind(List<String> scopes) {
        for (int i = scopes.size() - 1; i >= 0; i--) {
            for (String scope = scopes.get(i); !scope.isEmpty();
                    scope = scope.substring(0, Math.max(0, scope.lastIndexOf('.')))) {
                String kind = KINDS.get(scope);
                if (kind != null) {
                    return kind.isEmpty() ? null : kind;
                }
            }
        }
        return null;
    }
}
