package com.questionbank.user.mapper;

import java.util.List;

import com.questionbank.user.dto.IamDtos.SubjectGrant;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface SubjectScopeMapper {
    @Select("SELECT id FROM iam_user WHERE id=#{id} FOR UPDATE")
    Long lockUser(long id);

    @Select("""
            SELECT ur.id FROM iam_user_role ur JOIN iam_role r ON r.id=ur.role_id
            WHERE ur.user_id=#{user} AND r.code=#{role}
            """)
    Long assignment(@Param("user") long user, @Param("role") String role);

    @Select("""
            SELECT g.subject_id FROM iam_user_subject_scope g
            JOIN iam_user_role ur ON ur.id=g.user_role_id JOIN iam_role r ON r.id=ur.role_id
            JOIN subject s ON s.id=g.subject_id JOIN education_stage e ON e.id=s.stage_id
            WHERE ur.user_id=#{user} AND r.code=#{role} AND s.is_active=1 AND e.is_active=1
            ORDER BY g.subject_id
            """)
    List<Long> subjects(@Param("user") long user, @Param("role") String role);

    @Select("""
            SELECT r.code,e.name AS stage,s.name AS subject
            FROM iam_user_subject_scope g JOIN iam_user_role ur ON ur.id=g.user_role_id
            JOIN iam_role r ON r.id=ur.role_id JOIN subject s ON s.id=g.subject_id
            JOIN education_stage e ON e.id=s.stage_id
            WHERE ur.user_id=#{user} AND s.is_active=1 AND e.is_active=1
            ORDER BY e.sort_order,e.id,s.sort_order,s.id,r.code
            """)
    List<SubjectGrant> grants(long user);

    @Delete("DELETE FROM iam_user_subject_scope WHERE user_role_id=#{assignment}")
    void clear(long assignment);

    @Insert("""
            <script>
            INSERT INTO iam_user_subject_scope(user_role_id,subject_id,granted_by)
            SELECT #{assignment},s.id,#{actor} FROM subject s JOIN education_stage e ON e.id=s.stage_id
            WHERE s.is_active=1 AND e.is_active=1 AND s.id IN
            <foreach collection="subjects" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int grant(@Param("assignment") long assignment, @Param("subjects") List<Long> subjects, @Param("actor") long actor);
}
